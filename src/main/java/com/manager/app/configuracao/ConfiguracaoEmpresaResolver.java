package com.manager.app.configuracao;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

// Serviço único de configuração da empresa. É o bean ConfiguracaoEmpresaProperties da aplicação: os valores de app.* (arquivo) entram
// pelo binding normal e ficam como PADRÃO; os getters de empresa, marca, módulos e regras devolvem o PADRÃO mesclado com as linhas de
// configuracao_empresa (o banco vale sobre o arquivo; sem linha vale o arquivo). A mescla fica num snapshot em memória, imutável para
// quem lê, recarregado ao expirar o TTL curto ou quando alguém grava (invalidar). Etiquetas, impressos e links continuam só do arquivo
// nesta fatia. Sem JdbcTemplate (testes de serviço) ou com falha de leitura do banco, vale só o arquivo.
@Slf4j
public class ConfiguracaoEmpresaResolver extends ConfiguracaoEmpresaProperties implements InitializingBean {

    // rede de segurança caso a gravação aconteça em outra instância do servidor
    static final long TTL_NANOS = 20_000_000_000L; // folga para a propagação entre instâncias ficar abaixo de 30 s
    // depois de uma falha ao ler o banco, tenta de novo logo
    private static final long TTL_FALHA_NANOS = 5_000_000_000L;

    // cópia mutável usada só para montar o snapshot; quem lê recebe os objetos já prontos e não os altera
    public static final class Copia {
        final Empresa empresa;
        final Marca marca;
        final Modulos modulos;
        final Regras regras;

        Copia(Empresa empresa, Marca marca, Modulos modulos, Regras regras) {
            this.empresa = empresa;
            this.marca = marca;
            this.modulos = modulos;
            this.regras = regras;
        }
    }

    // noBanco = chaves cujo valor em vigor vem de configuracao_empresa (as demais valem o arquivo)
    private record Snapshot(Copia copia, long carregadoEm, long validadeNanos, java.util.Set<String> noBanco,
                            Etiquetas etiquetas, Impressos impressos, boolean etiquetasNoBanco, boolean impressosNoBanco) {
    }

    private final JdbcTemplate jdbc;
    // só depois do binding de app.*: antes disso os getters devolvem o objeto do arquivo (o binder precisa dele)
    private volatile boolean pronto;
    private volatile Snapshot snapshot;

    public ConfiguracaoEmpresaResolver(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void afterPropertiesSet() {
        this.pronto = true;
    }

    /** Para testes e usos sem banco: valores só do arquivo. */
    public static ConfiguracaoEmpresaResolver soArquivo(ConfiguracaoEmpresaProperties arquivo) {
        ConfiguracaoEmpresaResolver r = new ConfiguracaoEmpresaResolver(null);
        BeanUtils.copyProperties(arquivo, r);
        r.afterPropertiesSet();
        return r;
    }

    @Override
    public Empresa getEmpresa() {
        return pronto ? atual().empresa : super.getEmpresa();
    }

    @Override
    public Marca getMarca() {
        return pronto ? atual().marca : super.getMarca();
    }

    @Override
    public Modulos getModulos() {
        return pronto ? atual().modulos : super.getModulos();
    }

    @Override
    public Regras getRegras() {
        return pronto ? atual().regras : super.getRegras();
    }

    // etiquetas e impressos: tabelas vazias = o objeto do arquivo (o mesmo de sempre); com linhas, a tabela manda
    @Override
    public Etiquetas getEtiquetas() {
        return pronto ? snap().etiquetas() : super.getEtiquetas();
    }

    @Override
    public Impressos getImpressos() {
        return pronto ? snap().impressos() : super.getImpressos();
    }

    public Etiquetas etiquetasDoArquivo() {
        return super.getEtiquetas();
    }

    public Impressos impressosDoArquivo() {
        return super.getImpressos();
    }

    public boolean etiquetasVemDoBanco() {
        return snap().etiquetasNoBanco();
    }

    public boolean impressosVemDoBanco() {
        return snap().impressosNoBanco();
    }

    /** Descarta o snapshot: a próxima leitura recarrega do banco (chamado depois de gravar). */
    public void invalidar() {
        this.snapshot = null;
    }

    /** Valor em vigor (banco sobre arquivo) da chave, como texto. */
    public String valorEfetivo(ChaveConfiguracao chave) {
        return chave.ler(atual());
    }

    /** true quando o valor em vigor da chave foi gravado no banco (e não vem do arquivo). */
    public boolean valorVemDoBanco(ChaveConfiguracao chave) {
        return snap().noBanco().contains(chave.chave());
    }

    /** Valor que a chave teria sem nenhuma linha no banco (o do arquivo). */
    public String valorDoArquivo(ChaveConfiguracao chave) {
        return chave.ler(copiaDoArquivo());
    }

    private Copia atual() {
        return snap().copia();
    }

    private Snapshot snap() {
        Snapshot s = snapshot;
        long agora = System.nanoTime();
        if (s == null || agora - s.carregadoEm() > s.validadeNanos()) {
            synchronized (this) {
                s = snapshot;
                if (s == null || agora - s.carregadoEm() > s.validadeNanos()) {
                    s = carregar();
                    snapshot = s;
                }
            }
        }
        return s;
    }

    private Copia copiaDoArquivo() {
        return new Copia(copiar(super.getEmpresa(), new Empresa()), copiar(super.getMarca(), new Marca()),
                copiar(super.getModulos(), new Modulos()), copiar(super.getRegras(), new Regras()));
    }

    private static <T> T copiar(T origem, T destino) {
        BeanUtils.copyProperties(origem, destino);
        return destino;
    }

    private Snapshot carregar() {
        Copia copia = copiaDoArquivo();
        if (jdbc == null) return new Snapshot(copia, System.nanoTime(), Long.MAX_VALUE, java.util.Set.of(), super.getEtiquetas(), super.getImpressos(), false, false);
        try {
            Map<String, String> linhas = new LinkedHashMap<>();
            jdbc.query("SELECT chave, valor FROM configuracao_empresa", rs -> {
                linhas.put(rs.getString("chave"), rs.getString("valor"));
            });
            java.util.Set<String> noBanco = new java.util.HashSet<>();
            linhas.forEach((chave, valor) -> ChaveConfiguracao.porChave(chave).ifPresentOrElse(c -> {
                if (c.valido(valor)) {
                    c.aplicar(copia, valor);
                    noBanco.add(chave);
                }
                else log.warn("Configuração da empresa ignorada: valor inválido para a chave {}.", chave);
            }, () -> log.warn("Configuração da empresa ignorada: chave desconhecida {}.", chave)));
            Etiquetas etiquetas = super.getEtiquetas();
            Impressos impressos = super.getImpressos();
            boolean etiquetasNoBanco = false;
            boolean impressosNoBanco = false;
            try {
                var modelos = ModelosEfetivos.etiquetas(jdbc, super.getEtiquetas());
                if (modelos != null) {
                    etiquetas = modelos;
                    etiquetasNoBanco = true;
                }
                var imp = ModelosEfetivos.impressos(jdbc, super.getImpressos());
                if (imp != null) {
                    impressos = imp;
                    impressosNoBanco = true;
                }
            } catch (RuntimeException e) {
                log.warn("Modelos de etiqueta e impressos do banco ignorados ({}); vale o arquivo.", e.getClass().getSimpleName());
            }
            return new Snapshot(copia, System.nanoTime(), TTL_NANOS, noBanco, etiquetas, impressos, etiquetasNoBanco, impressosNoBanco);
        } catch (RuntimeException e) {
            // tabela ainda inexistente (migration em andamento) ou banco indisponível: vale o arquivo e tenta de novo em instantes
            log.warn("Não foi possível ler a configuração da empresa no banco ({}); vale a do arquivo.", e.getClass().getSimpleName());
            return new Snapshot(copiaDoArquivo(), System.nanoTime(), TTL_FALHA_NANOS, java.util.Set.of(), super.getEtiquetas(), super.getImpressos(), false, false);
        }
    }
}
