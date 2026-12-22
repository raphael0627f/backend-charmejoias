package com.manager.app.configuracao;

import com.manager.app.configuracao.ChaveConfiguracao.Grupo;
import com.manager.app.configuracao.dto.ConfiguracaoAdminDTO;
import com.manager.app.configuracao.dto.ConfiguracaoAdminDTO.Aviso;
import com.manager.app.configuracao.dto.ConfiguracaoAdminDTO.Historico;
import com.manager.app.configuracao.dto.ConfiguracaoAdminDTO.Item;
import com.manager.app.security.AcessoNegadoException;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.usuario.Permissao;
import com.manager.app.usuario.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.manager.app.configuracao.ChaveConfiguracao.*;

// regras da tela de configuração da empresa (etapa 2H, fatia B): o que cada papel enxerga e altera, validações de negócio
// (contraste, dependências entre módulos), avisos de dados existentes ao desligar módulo (com confirmação) e histórico.
// A gravação em si (valor, auditoria e invalidação do snapshot, na mesma transação) é do ConfiguracaoEmpresaGravacaoService.
@Service
@RequiredArgsConstructor
public class ConfiguracaoEmpresaAdminService {

    // o autor com este perfil só aparece com o nome real para quem também é do sistema; os demais veem "Sistema"
    static final String PERFIL_SUPER_ADMIN = "SUPER_ADMIN";
    static final String NOME_NEUTRO = "Sistema";
    // fundo contra o qual a cor primária escura (texto e links sobre fundo claro) é medida
    static final String FUNDO_CLARO = "#ffffff";

    // módulo -> módulos dos quais depende (verificado pelos imports/serviços: fluxo de caixa e InfinitePay leem títulos do financeiro;
    // montagem e planejador de rota trabalham sobre os pedidos). Indicadores, backup, SPC, agenda, nota fiscal, joias e mostruário não dependem de outro módulo.
    static final Map<ChaveConfiguracao, List<ChaveConfiguracao>> REQUISITOS = new EnumMap<>(ChaveConfiguracao.class);

    static {
        REQUISITOS.put(MODULO_FLUXO_CAIXA, List.of(MODULO_FINANCEIRO));
        REQUISITOS.put(MODULO_INFINITEPAY, List.of(MODULO_FINANCEIRO));
        REQUISITOS.put(MODULO_MONTAGEM, List.of(MODULO_PEDIDOS));
        REQUISITOS.put(MODULO_PLANEJADOR_ROTA, List.of(MODULO_PEDIDOS));
    }

    private final ConfiguracaoEmpresaResolver resolver;
    private final ConfiguracaoEmpresaGravacaoService gravacao;
    private final JdbcTemplate jdbc;
    private final UsuarioRepository usuarioRepository;

    // ---- leitura ----

    public List<Item> listar(Set<String> permissoes) {
        List<Item> itens = new ArrayList<>();
        for (ChaveConfiguracao chave : values()) {
            if (pode(permissoes, chave)) itens.add(item(chave));
        }
        return itens;
    }

    private Item item(ChaveConfiguracao chave) {
        List<String> depende = REQUISITOS.getOrDefault(chave, List.of()).stream().map(ChaveConfiguracao::chave).toList();
        return new Item(chave.chave(), chave.grupo().name(), chave.rotulo(), chave.tipo().name(), resolver.valorEfetivo(chave),
                resolver.valorDoArquivo(chave), resolver.valorVemDoBanco(chave) ? "BANCO" : "ARQUIVO", depende);
    }

    private static boolean pode(Set<String> permissoes, ChaveConfiguracao chave) {
        return permissoes.contains(chave.permissaoExigida().name());
    }

    // ---- escrita ----

    /** Resultado de aplicar: itens gravados ou, quando exige confirmação, a lista de avisos (nada foi gravado). */
    public record Aplicacao(List<Item> itens, List<Aviso> avisos) {
    }

    public Aplicacao aplicar(List<ConfiguracaoAdminDTO.Alteracao> alteracoes, boolean confirmar, Set<String> permissoes, String login) {
        Map<ChaveConfiguracao, String> novos = new LinkedHashMap<>();
        for (var a : alteracoes) {
            ChaveConfiguracao chave = chaveOuErro(a.chave());
            exigirPermissao(permissoes, chave);
            if (novos.containsKey(chave)) {
                throw new ItemInvalidoException("A configuração \"" + chave.rotulo() + "\" foi informada mais de uma vez.");
            }
            String valor = a.valor() == null ? null : a.valor().trim();
            validar(chave, valor);
            novos.put(chave, valor);
        }
        return gravarOuAvisar(novos, confirmar, login, false);
    }

    /** Volta a chave ao valor do arquivo (apaga a linha do banco). Pode exigir confirmação se desligar um módulo com dados. */
    public Aplicacao restaurar(String chaveTexto, boolean confirmar, Set<String> permissoes, String login) {
        ChaveConfiguracao chave = chaveOuErro(chaveTexto);
        exigirPermissao(permissoes, chave);
        Map<ChaveConfiguracao, String> alvo = new LinkedHashMap<>();
        alvo.put(chave, resolver.valorDoArquivo(chave));
        return gravarOuAvisar(alvo, confirmar, login, true);
    }

    private Aplicacao gravarOuAvisar(Map<ChaveConfiguracao, String> novos, boolean confirmar, String login, boolean restaurar) {
        validarDependencias(novos);
        List<Aviso> avisos = avisos(novos);
        if (!avisos.isEmpty() && !confirmar) return new Aplicacao(List.of(), avisos);
        UUID usuarioId = usuarioRepository.findByUsuario(login).map(u -> u.getId()).orElse(null);
        if (restaurar) {
            novos.keySet().forEach(c -> gravacao.restaurar(c, usuarioId));
        } else {
            gravacao.gravar(novos, usuarioId);
        }
        return new Aplicacao(novos.keySet().stream().map(this::item).toList(), List.of());
    }

    private static ChaveConfiguracao chaveOuErro(String texto) {
        return porChave(texto == null ? "" : texto.trim())
                .orElseThrow(() -> new ItemInvalidoException("Configuração desconhecida: " + texto + "."));
    }

    private static void exigirPermissao(Set<String> permissoes, ChaveConfiguracao chave) {
        if (!pode(permissoes, chave)) {
            throw new AcessoNegadoException("Você não tem permissão para alterar esta configuração.",
                    "Exige " + chave.permissaoExigida() + " para a chave " + chave.chave());
        }
    }

    // formato do valor e regras de negócio por chave
    void validar(ChaveConfiguracao chave, String valor) {
        if (!chave.valido(valor)) throw new ItemInvalidoException(chave.mensagemInvalido());
        if (chave == MARCA_COR_PRIMARIA_ESCURA) {
            double razao = ContrasteCor.razao(valor, FUNDO_CLARO);
            if (razao < ContrasteCor.MINIMO) {
                throw new ItemInvalidoException(String.format(Locale.forLanguageTag("pt-BR"),
                        "A cor primária escura deve ter contraste mínimo de 4,5:1 com o fundo branco (valor informado: %.2f:1).", razao));
            }
        }
    }

    // combinação inválida: módulo ligado cujo requisito ficaria desligado (só verifica pares que envolvem chaves desta alteração)
    private void validarDependencias(Map<ChaveConfiguracao, String> novos) {
        for (var requisito : REQUISITOS.entrySet()) {
            ChaveConfiguracao dependente = requisito.getKey();
            for (ChaveConfiguracao base : requisito.getValue()) {
                if (!novos.containsKey(dependente) && !novos.containsKey(base)) continue;
                if (ligado(dependente, novos) && !ligado(base, novos)) {
                    throw new ItemInvalidoException("O módulo \"" + dependente.rotulo() + "\" depende do módulo \"" + base.rotulo()
                            + "\". Ligue o módulo \"" + base.rotulo() + "\" ou desligue o módulo \"" + dependente.rotulo() + "\".");
                }
            }
        }
    }

    private boolean ligado(ChaveConfiguracao modulo, Map<ChaveConfiguracao, String> novos) {
        String valor = novos.containsKey(modulo) ? novos.get(modulo) : resolver.valorEfetivo(modulo);
        return "true".equals(valor);
    }

    // ---- avisos ao desligar módulo com dados (nunca se apaga nada) ----

    private List<Aviso> avisos(Map<ChaveConfiguracao, String> novos) {
        List<Aviso> avisos = new ArrayList<>();
        for (var e : novos.entrySet()) {
            ChaveConfiguracao chave = e.getKey();
            if (chave.grupo() != Grupo.MODULO) continue;
            boolean estavaLigado = "true".equals(resolver.valorEfetivo(chave));
            if (!estavaLigado || !"false".equals(e.getValue())) continue;
            String mensagem = mensagemDoModulo(chave);
            if (mensagem != null) avisos.add(new Aviso(chave.chave(), chave.rotulo(), mensagem));
        }
        return avisos;
    }

    private String mensagemDoModulo(ChaveConfiguracao modulo) {
        String mantidos = " Os dados não serão apagados e voltam a ficar disponíveis quando o módulo for ligado novamente.";
        switch (modulo) {
            case MODULO_FINANCEIRO -> {
                long receber = contar("SELECT count(*) FROM conta_receber WHERE situacao IN ('ABERTO','RECEBIDO_PARCIAL')");
                long pagar = contar("SELECT count(*) FROM conta_pagar WHERE situacao IN ('ABERTO','PAGO_PARCIAL')");
                long recorrencias = contar("SELECT count(*) FROM conta_pagar_recorrencia WHERE ativa");
                if (receber + pagar + recorrencias == 0) return null;
                return "Existem " + receber + " título(s) a receber e " + pagar + " título(s) a pagar em aberto e " + recorrencias
                        + " recorrência(s) ativa(s). Com o módulo Financeiro desligado, eles ficam inacessíveis e as recorrências deixam de gerar títulos." + mantidos;
            }
            case MODULO_NOTA_FISCAL -> {
                long andamento = contar("SELECT count(*) FROM notas_fiscais WHERE status IN ('ENVIADA','CANCELAMENTO_SOLICITADO')");
                long rascunhos = contar("SELECT count(*) FROM notas_fiscais WHERE status = 'RASCUNHO'");
                if (andamento + rascunhos == 0) return null;
                return "Existem " + andamento + " nota(s) fiscal(is) em andamento (enviadas ou com cancelamento solicitado) e " + rascunhos
                        + " rascunho(s). Com o módulo desligado, a consulta automática de status é suspensa e as notas ficam inacessíveis." + mantidos;
            }
            case MODULO_INFINITEPAY -> {
                long eventos = contar("SELECT count(*) FROM infinitepay_evento WHERE status IN ('AGUARDANDO','RECEBIDO','REVISAO')");
                long links = contar("SELECT count(*) FROM conta_receber_link_pagamento WHERE status = 'ATIVO'");
                if (eventos + links == 0) return null;
                return "Existem " + eventos + " evento(s) de pagamento pendente(s) ou em revisão e " + links
                        + " link(s) de pagamento ativo(s). Com o módulo desligado, a baixa automática deixa de ser executada." + mantidos;
            }
            case MODULO_JOIAS -> {
                long consignacoes = contar("SELECT count(*) FROM consignacoes WHERE tipo = 'JOIA'");
                long pedidos = contar("SELECT count(*) FROM pedidos WHERE tipo = 'JOIA'");
                long acertos = contar("SELECT count(*) FROM acertos_joia");
                if (consignacoes + pedidos + acertos == 0) return null;
                return "Existem " + consignacoes + " consignação(ões) e " + pedidos + " pedido(s) do tipo Joia e " + acertos
                        + " acerto(s) de joia. Com o módulo desligado, o cadastro de joias, o acerto de joias e a nota fiscal com joias ficam indisponíveis." + mantidos;
            }
            case MODULO_MONTAGEM -> {
                long montagens = contar("SELECT count(*) FROM montagens_mostruario WHERE status IN ('ABERTA','EM_MONTAGEM')");
                if (montagens == 0) return null;
                return "Existem " + montagens + " montagem(ns) em aberto ou em andamento." + mantidos;
            }
            case MODULO_PEDIDOS -> {
                long pedidos = contar("SELECT count(*) FROM pedidos WHERE status NOT IN ('ENVIADO','CANCELADO')");
                if (pedidos == 0) return null;
                return "Existem " + pedidos + " pedido(s) em andamento (separação, separado ou revisão)." + mantidos;
            }
            case MODULO_BACKUP -> {
                return "O backup automático diário deixará de ser executado e a tela de backups ficará indisponível." + mantidos;
            }
            default -> {
                return null;
            }
        }
    }

    private long contar(String sql) {
        try {
            Long n = jdbc.queryForObject(sql, Long.class);
            return n == null ? 0 : n;
        } catch (DataAccessException e) {
            // tabela ausente em instalação sem o módulo: nada a avisar
            return 0;
        }
    }

    // ---- histórico ----

    public Page<Historico> historico(String chaveFiltro, Pageable pageable, Set<String> permissoes) {
        List<String> permitidas = new ArrayList<>();
        for (ChaveConfiguracao c : values()) {
            if (pode(permissoes, c) && (chaveFiltro == null || chaveFiltro.isBlank() || c.chave().equals(chaveFiltro.trim()))) permitidas.add(c.chave());
        }
        // imagens da marca: mesma permissão da marca (configuração da empresa)
        if (permissoes.contains(Permissao.CONFIGURACAO_EMPRESA_GERENCIAR.name())) {
            for (ImagemMarca i : ImagemMarca.values()) {
                if (chaveFiltro == null || chaveFiltro.isBlank() || i.chave().equals(chaveFiltro.trim())) permitidas.add(i.chave());
            }
        }
        // etiquetas, impressos e as imagens deles: mesma permissão da marca
        String extraCount = "";
        String extraSelect = "";
        if (permissoes.contains(Permissao.CONFIGURACAO_EMPRESA_GERENCIAR.name())) {
            boolean semFiltro = chaveFiltro == null || chaveFiltro.isBlank();
            String f = semFiltro ? "" : chaveFiltro.trim();
            for (String k : new String[]{ConfiguracaoModelosAdminService.CHAVE_ETIQUETAS, ConfiguracaoModelosAdminService.CHAVE_IMPRESSOS}) {
                if (semFiltro || k.equals(f)) permitidas.add(k);
            }
            if (semFiltro) {
                extraCount = " OR chave LIKE 'imagens.etiqueta.%' OR chave LIKE 'imagens.impresso.%'";
                extraSelect = " OR a.chave LIKE 'imagens.etiqueta.%' OR a.chave LIKE 'imagens.impresso.%'";
            } else if (f.startsWith("imagens.etiqueta.") || f.startsWith("imagens.impresso.")) {
                permitidas.add(f);
            }
        }
        if (permissoes.contains(Permissao.LINKS_GERENCIAR.name()) && (chaveFiltro == null || chaveFiltro.isBlank() || ConfiguracaoLinkService.CHAVE_HISTORICO.equals(chaveFiltro.trim()))) {
            permitidas.add(ConfiguracaoLinkService.CHAVE_HISTORICO);
        }
        if (permitidas.isEmpty()) {
            if (chaveFiltro != null && !chaveFiltro.isBlank() && porChave(chaveFiltro.trim()).isEmpty() && ImagemMarca.porChave(chaveFiltro.trim()).isEmpty() && !ConfiguracaoLinkService.CHAVE_HISTORICO.equals(chaveFiltro.trim())) {
                throw new ObjetoNaoEncontradoException("Configuração não encontrada.");
            }
            return new PageImpl<>(List.of(), pageable, 0);
        }
        boolean leitorDoSistema = permissoes.contains(Permissao.CONFIGURACAO_SISTEMA_GERENCIAR.name());
        String marcas = String.join(",", java.util.Collections.nCopies(permitidas.size(), "?"));
        Long total = jdbc.queryForObject("SELECT count(*) FROM configuracao_empresa_auditoria WHERE chave IN (" + marcas + ")" + extraCount, Long.class, permitidas.toArray());
        List<Object> args = new ArrayList<>(permitidas);
        args.add(pageable.getPageSize());
        args.add(pageable.getOffset());
        List<Historico> linhas = jdbc.query("""
                SELECT a.id, a.chave, a.acao, a.valor_anterior, a.valor_novo, a.alterado_em,
                       COALESCE(NULLIF(u.primeiro_nome, ''), u.usuario) AS autor, p.nome AS perfil
                  FROM configuracao_empresa_auditoria a
                  LEFT JOIN usuarios u ON u.id = a.alterado_por_id
                  LEFT JOIN perfis p ON p.id = u.perfil_id
                 WHERE a.chave IN (""" + marcas + """
                )""" + extraSelect + """

                 ORDER BY a.alterado_em DESC, a.id DESC
                 LIMIT ? OFFSET ?
                """, (rs, i) -> {
            ChaveConfiguracao chave = porChave(rs.getString("chave")).orElse(null);
            String perfil = rs.getString("perfil");
            String autor = rs.getString("autor");
            // o super admin nunca aparece para quem não é do sistema; autor removido também fica neutro
            boolean oculto = autor == null || (PERFIL_SUPER_ADMIN.equals(perfil) && !leitorDoSistema);
            var imagem = ImagemMarca.porChave(rs.getString("chave"));
            return new Historico(rs.getLong("id"), rs.getString("chave"), chave != null ? chave.rotulo() : imagem.map(ImagemMarca::rotulo).orElse(rotuloOutro(rs.getString("chave"))),
                    chave != null ? chave.grupo().name() : imagem.isPresent() ? "MARCA" : "links".equals(rs.getString("chave")) ? "LINKS" : rotuloOutro(rs.getString("chave")).equals(rs.getString("chave")) ? null : "MARCA", rs.getString("acao"), rs.getString("valor_anterior"), rs.getString("valor_novo"),
                    rs.getTimestamp("alterado_em").toLocalDateTime(), oculto ? NOME_NEUTRO : autor);
        }, args.toArray());
        return new PageImpl<>(linhas, pageable, total == null ? 0 : total);
    }

    // rótulos do histórico para chaves que não são do catálogo de valores
    private static String rotuloOutro(String chave) {
        if ("links".equals(chave)) return "Links úteis";
        if ("etiquetas".equals(chave)) return "Modelos de etiqueta";
        if ("impressos".equals(chave)) return "Impressos da consignação";
        if (chave.startsWith("imagens.etiqueta.")) return "Imagem de etiqueta (" + chave.substring("imagens.etiqueta.".length()) + ")";
        if (chave.startsWith("imagens.impresso.")) return "Imagem de impresso (" + chave.substring("imagens.impresso.".length()) + ")";
        return chave;
    }
}
