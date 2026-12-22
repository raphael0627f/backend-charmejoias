package com.manager.app.configuracao;

import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.etiqueta.EtiquetaService;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.usuario.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// modelos de etiqueta e impressos da consignação por tela: escolhe entre os do build (ModelosCatalogo), nunca um arquivo livre.
// Tabelas vazias = vale o arquivo (app.etiquetas / app.impressos); com linhas, a tabela manda.
@Service
@RequiredArgsConstructor
public class ConfiguracaoModelosAdminService {

    static final String CHAVE_ETIQUETAS = "etiquetas";
    static final String CHAVE_IMPRESSOS = "impressos";
    static final int MAX_ROTULO = 80;

    private final JdbcTemplate jdbc;
    private final ConfiguracaoEmpresaResolver resolver;
    private final ConfiguracaoImagemService imagens;
    private final UsuarioRepository usuarioRepository;
    private final EtiquetaService etiquetaService;
    private final ConsignacaoService consignacaoService;

    @Value("${app.storage.relatorio-path}")
    private String relatorioPath;

    // ---------- DTOs ----------

    public record ImagemInfo(String parametro, String origem, String tipo, Integer tamanho, Integer largura, Integer altura, LocalDateTime atualizadoEm, String atualizadoPor) {
    }

    public record EtiquetaItem(String id, String rotuloPadrao, String rotulo, String relatorio, boolean usaTamanho, boolean ativo, boolean padrao, int ordem, List<ImagemInfo> imagens) {
    }

    public record EtiquetasResposta(String origem, String modeloPadrao, List<EtiquetaItem> modelos) {
    }

    public record EtiquetaEntrada(String id, Boolean ativo, String rotulo) {
    }

    public record EtiquetasRequest(List<EtiquetaEntrada> modelos, String modeloPadrao) {
    }

    public record ImpressoItem(String tipo, boolean ativo, String rotulo, String relatorio, String relatorioSemCliente, int ordem, List<ImagemInfo> imagens) {
    }

    public record Layout(String arquivo, String rotulo) {
    }

    public record ImpressosResposta(String origem, List<String> layoutsDisponiveis, List<Layout> layouts, List<ImpressoItem> impressos) {
    }

    public record ImpressoEntrada(String tipo, Boolean ativo, String rotulo, String relatorio, String relatorioSemCliente) {
    }

    public record ImpressosRequest(List<ImpressoEntrada> impressos) {
    }

    // ---------- etiquetas: leitura ----------

    public EtiquetasResposta etiquetas() {
        var efetivas = resolver.getEtiquetas();
        List<EtiquetaItem> itens = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        var linhas = ModelosEfetivos.linhasEtiqueta(jdbc);
        int ordem = 0;
        for (var m : efetivas.getModelos()) {
            var c = ModelosCatalogo.etiqueta(m.getId());
            if (c.isEmpty()) continue;
            vistos.add(c.get().id());
            itens.add(itemEtiqueta(c.get(), m.getRotulo(), true, m.getId().equalsIgnoreCase(efetivas.getModeloPadrao()), ordem++));
        }
        for (var c : ModelosCatalogo.ETIQUETAS) {
            if (vistos.contains(c.id())) continue;
            String rotulo = linhas.stream().filter(l -> l.id().equals(c.id())).map(ModelosEfetivos.LinhaEtiqueta::rotulo).filter(r -> r != null && !r.isBlank()).findFirst()
                    .orElse(resolver.etiquetasDoArquivo().getModelos().stream().filter(m -> m.getId().equalsIgnoreCase(c.id())).map(ConfiguracaoEmpresaProperties.ModeloEtiqueta::getRotulo).findFirst().orElse(c.rotuloPadrao()));
            itens.add(itemEtiqueta(c, rotulo, false, false, ordem++));
        }
        return new EtiquetasResposta(resolver.etiquetasVemDoBanco() ? "BANCO" : "ARQUIVO", efetivas.getModeloPadrao(), itens);
    }

    private EtiquetaItem itemEtiqueta(ModelosCatalogo.Etiqueta c, String rotulo, boolean ativo, boolean padrao, int ordem) {
        var efetivo = resolver.getEtiquetas().getModelos().stream().filter(m -> m.getId().equalsIgnoreCase(c.id())).findFirst().orElse(null);
        List<ImagemInfo> infos = new ArrayList<>();
        for (String p : List.of("logo", "rodape", "instagram")) {
            if (!c.aceita(p)) continue;
            String arquivo = efetivo != null ? arquivoDe(efetivo, p) : c.padrao(p);
            infos.add(info(p, chaveImagemEtiqueta(c.id(), p), arquivo != null && !arquivo.isBlank() && getClass().getResource("/images/" + arquivo) != null));
        }
        return new EtiquetaItem(c.id(), c.rotuloPadrao(), rotulo, c.relatorio(), c.usaTamanho(), ativo, padrao, ordem, infos);
    }

    private static String arquivoDe(ConfiguracaoEmpresaProperties.ModeloEtiqueta m, String p) {
        return switch (p) {
            case "logo" -> m.getLogo();
            case "rodape" -> m.getRodape();
            default -> m.getInstagram();
        };
    }

    private ImagemInfo info(String parametro, String chave, boolean temArquivo) {
        var b = imagens.doBancoPorChave(chave);
        if (b.isPresent()) {
            var i = b.get();
            return new ImagemInfo(parametro, "BANCO", i.tipo(), i.tamanho(), i.largura(), i.altura(), i.atualizadoEm(), i.atualizadoPor());
        }
        return new ImagemInfo(parametro, temArquivo ? "ARQUIVO" : "NENHUMA", null, null, null, null, null, null);
    }

    static String chaveImagemEtiqueta(String id, String parametro) {
        return "imagens.etiqueta." + id.toUpperCase(Locale.ROOT) + "." + parametro;
    }

    static String chaveImagemImpresso(String tipo, String parte) {
        return "imagens.impresso." + tipo.toUpperCase(Locale.ROOT) + "." + parte;
    }

    // ---------- etiquetas: escrita ----------

    @Transactional
    public void salvarEtiquetas(EtiquetasRequest r, String login) {
        if (r == null || r.modelos() == null || r.modelos().isEmpty()) throw new ItemInvalidoException("Informe os modelos de etiqueta.");
        List<ModelosEfetivos.LinhaEtiqueta> novas = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        int ordem = 0;
        for (EtiquetaEntrada e : r.modelos()) {
            var c = ModelosCatalogo.etiqueta(e == null ? null : e.id())
                    .orElseThrow(() -> new ItemInvalidoException("Modelo de etiqueta inexistente: " + (e == null ? "" : e.id()) + "."));
            if (!ids.add(c.id())) throw new ItemInvalidoException("O modelo " + c.id() + " foi informado mais de uma vez.");
            String rotulo = e.rotulo() == null || e.rotulo().isBlank() ? null : validarRotulo(e.rotulo());
            boolean ativo = e.ativo() == null || e.ativo();
            if (ativo) exigirModeloDisponivel(c);
            novas.add(new ModelosEfetivos.LinhaEtiqueta(c.id(), ativo, rotulo, ordem++, false));
        }
        var ativos = novas.stream().filter(ModelosEfetivos.LinhaEtiqueta::ativo).map(ModelosEfetivos.LinhaEtiqueta::id).toList();
        if (ativos.isEmpty()) throw new ItemInvalidoException("Deixe ao menos um modelo de etiqueta ativo.");
        String padrao = r.modeloPadrao() == null || r.modeloPadrao().isBlank() ? ativos.get(0) : r.modeloPadrao().trim().toUpperCase(Locale.ROOT);
        if (!ativos.contains(padrao)) throw new ItemInvalidoException("O modelo padrão precisa estar ativo.");
        var arquivo = resolver.etiquetasDoArquivo();
        for (String legado : new String[]{arquivo.getModeloLegadoTinta(), arquivo.getModeloLegadoPadrao()}) {
            if (legado != null && !legado.isBlank() && !ativos.contains(legado.trim().toUpperCase(Locale.ROOT))) {
                throw new ItemInvalidoException("O modelo " + legado + " é usado pelas requisições antigas de etiqueta e precisa ficar ativo.");
            }
        }
        String anterior = descricaoEtiquetas();
        UUID usuarioId = usuario(login);
        jdbc.update("DELETE FROM configuracao_etiqueta_modelo");
        for (var l : novas) {
            jdbc.update("INSERT INTO configuracao_etiqueta_modelo (id, ativo, rotulo, ordem, padrao, atualizado_por_id) VALUES (?, ?, ?, ?, ?, ?)",
                    l.id(), l.ativo(), l.rotulo(), l.ordem(), l.id().equals(padrao), usuarioId);
        }
        String novo = descricaoEtiquetas();
        if (!novo.equals(anterior)) auditar(CHAVE_ETIQUETAS, "ALTERADO", anterior, novo, usuarioId);
        invalidarAposCommit();
    }

    @Transactional
    public void restaurarEtiquetas(String login) {
        String anterior = descricaoEtiquetas();
        if (jdbc.update("DELETE FROM configuracao_etiqueta_modelo") > 0) {
            auditar(CHAVE_ETIQUETAS, "RESTAURADO", anterior, null, usuario(login));
        }
        invalidarAposCommit();
    }

    private String descricaoEtiquetas() {
        return ModelosEfetivos.linhasEtiqueta(jdbc).stream().map(l -> l.id() + (l.ativo() ? "" : " (inativo)") + (l.padrao() ? " [padrão]" : "") + (l.rotulo() == null ? "" : " \"" + l.rotulo() + "\""))
                .collect(Collectors.joining("; "));
    }

    private void exigirModeloDisponivel(ModelosCatalogo.Etiqueta c) {
        if (getClass().getResource("/reports/etiqueta/" + c.relatorio()) == null) {
            throw new ItemInvalidoException("O modelo " + c.id() + " não está disponível nesta versão do sistema.");
        }
        for (String p : List.of("logo", "rodape", "instagram")) {
            if (!c.aceita(p)) continue;
            boolean doBanco = imagens.doBancoPorChave(chaveImagemEtiqueta(c.id(), p)).isPresent();
            if (!doBanco && getClass().getResource("/images/" + c.padrao(p)) == null) {
                throw new ItemInvalidoException("A imagem \"" + p + "\" do modelo " + c.id() + " não existe; envie uma imagem antes de ativar.");
            }
        }
    }

    @Transactional
    public void enviarImagemEtiqueta(String id, String parametro, byte[] bytes, String login) {
        var c = catalogoEtiqueta(id);
        exigirParametro(c, parametro);
        imagens.salvarPorChave(chaveImagemEtiqueta(c.id(), parametro), true, bytes, login);
    }

    @Transactional
    public void restaurarImagemEtiqueta(String id, String parametro, String login) {
        var c = catalogoEtiqueta(id);
        exigirParametro(c, parametro);
        imagens.restaurarPorChave(chaveImagemEtiqueta(c.id(), parametro), login);
    }

    private static void exigirParametro(ModelosCatalogo.Etiqueta c, String parametro) {
        if (parametro == null || !c.aceita(parametro.toLowerCase(Locale.ROOT))) throw new ObjetoNaoEncontradoException("Imagem não encontrada para este modelo.");
    }

    private static ModelosCatalogo.Etiqueta catalogoEtiqueta(String id) {
        return ModelosCatalogo.etiqueta(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Modelo de etiqueta não encontrado."));
    }

    public byte[] previaEtiqueta(String id) {
        return etiquetaService.gerarPrevia(catalogoEtiqueta(id));
    }

    // ---------- impressos ----------

    public ImpressosResposta impressos() {
        var efetivos = resolver.getImpressos().getConsignacao();
        var arquivo = resolver.impressosDoArquivo().getConsignacao();
        List<ImpressoItem> itens = new ArrayList<>();
        int ordem = 0;
        Set<String> vistos = new HashSet<>();
        for (var i : efetivos) {
            if (i.getTipo() == null || !ModelosCatalogo.tipoImpressoValido(i.getTipo())) continue;
            vistos.add(i.getTipo().toUpperCase(Locale.ROOT));
            itens.add(new ImpressoItem(i.getTipo().toUpperCase(Locale.ROOT), true, i.getRotulo(), i.getRelatorio(), i.relatorioPara(true), ordem++, imagensImpresso(i)));
        }
        for (String tipo : ModelosCatalogo.TIPOS_IMPRESSO) {
            if (vistos.contains(tipo)) continue;
            var doArquivo = arquivo.stream().filter(i -> tipo.equalsIgnoreCase(i.getTipo())).findFirst().orElse(null);
            var linha = ModelosEfetivos.linhasImpresso(jdbc).stream().filter(l -> l.tipo().equals(tipo)).findFirst().orElse(null);
            String rotulo = linha != null ? linha.rotulo() : doArquivo != null ? doArquivo.getRotulo() : tipo;
            String rel = linha != null ? linha.relatorio() : doArquivo != null ? doArquivo.getRelatorio() : null;
            String relSem = linha != null ? linha.relatorioSemCliente() : doArquivo != null ? doArquivo.relatorioPara(true) : null;
            var base = doArquivo != null ? doArquivo : new ConfiguracaoEmpresaProperties.ImpressoConsignacao();
            base.setTipo(tipo);
            itens.add(new ImpressoItem(tipo, false, rotulo, rel, relSem, ordem++, imagensImpresso(base)));
        }
        return new ImpressosResposta(resolver.impressosVemDoBanco() ? "BANCO" : "ARQUIVO", new ArrayList<>(ModelosCatalogo.layoutsImpresso()),
                ModelosCatalogo.layoutsImpresso().stream().map(a -> new Layout(a, ModelosCatalogo.rotuloLayout(a))).toList(), itens);
    }

    private List<ImagemInfo> imagensImpresso(ConfiguracaoEmpresaProperties.ImpressoConsignacao i) {
        List<ImagemInfo> r = new ArrayList<>();
        r.add(info("cabecalho", chaveImagemImpresso(i.getTipo(), "cabecalho"), arquivoExiste(i.getCabecalho())));
        r.add(info("rodape", chaveImagemImpresso(i.getTipo(), "rodape"), arquivoExiste(i.getRodape())));
        return r;
    }

    private boolean arquivoExiste(String nome) {
        return nome != null && !nome.isBlank() && Files.isRegularFile(Path.of(relatorioPath, nome));
    }

    @Transactional
    public void salvarImpressos(ImpressosRequest r, String login) {
        if (r == null || r.impressos() == null || r.impressos().isEmpty()) throw new ItemInvalidoException("Informe os impressos.");
        Set<String> layouts = ModelosCatalogo.layoutsImpresso();
        List<ModelosEfetivos.LinhaImpresso> novas = new ArrayList<>();
        Set<String> tipos = new HashSet<>();
        int ordem = 0;
        for (ImpressoEntrada e : r.impressos()) {
            if (e == null || !ModelosCatalogo.tipoImpressoValido(e.tipo())) throw new ItemInvalidoException("Tipo de impresso inexistente: " + (e == null ? "" : e.tipo()) + ".");
            String tipo = e.tipo().trim().toUpperCase(Locale.ROOT);
            if (!tipos.add(tipo)) throw new ItemInvalidoException("O impresso " + tipo + " foi informado mais de uma vez.");
            String rotulo = validarRotulo(e.rotulo());
            String rel = e.relatorio() == null ? "" : e.relatorio().trim();
            String relSem = e.relatorioSemCliente() == null || e.relatorioSemCliente().isBlank() ? rel : e.relatorioSemCliente().trim();
            if (!layouts.contains(rel) || !layouts.contains(relSem)) throw new ItemInvalidoException("Layout de impresso inexistente neste sistema.");
            boolean ativo = e.ativo() == null || e.ativo();
            if (ativo) exigirImagensDoImpresso(tipo);
            novas.add(new ModelosEfetivos.LinhaImpresso(tipo, ativo, rotulo, rel, relSem, ordem++));
        }
        if (novas.stream().noneMatch(ModelosEfetivos.LinhaImpresso::ativo)) throw new ItemInvalidoException("Deixe ao menos um impresso ativo.");
        String anterior = descricaoImpressos();
        UUID usuarioId = usuario(login);
        jdbc.update("DELETE FROM configuracao_impresso");
        for (var l : novas) {
            jdbc.update("INSERT INTO configuracao_impresso (tipo, ativo, rotulo, relatorio, relatorio_sem_cliente, ordem, atualizado_por_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    l.tipo(), l.ativo(), l.rotulo(), l.relatorio(), l.relatorioSemCliente(), l.ordem(), usuarioId);
        }
        String novo = descricaoImpressos();
        if (!novo.equals(anterior)) auditar(CHAVE_IMPRESSOS, "ALTERADO", anterior, novo, usuarioId);
        invalidarAposCommit();
    }

    @Transactional
    public void restaurarImpressos(String login) {
        String anterior = descricaoImpressos();
        if (jdbc.update("DELETE FROM configuracao_impresso") > 0) {
            auditar(CHAVE_IMPRESSOS, "RESTAURADO", anterior, null, usuario(login));
        }
        invalidarAposCommit();
    }

    private String descricaoImpressos() {
        return ModelosEfetivos.linhasImpresso(jdbc).stream().map(l -> l.tipo() + (l.ativo() ? "" : " (inativo)") + " \"" + l.rotulo() + "\" " + l.relatorio() + "/" + l.relatorioSemCliente())
                .collect(Collectors.joining("; "));
    }

    // cabeçalho e rodapé precisam existir (enviados pela tela ou no arquivo da pasta de relatórios do servidor)
    private void exigirImagensDoImpresso(String tipo) {
        var doArquivo = resolver.impressosDoArquivo().getConsignacao().stream().filter(i -> tipo.equalsIgnoreCase(i.getTipo())).findFirst().orElse(null);
        for (String parte : ModelosCatalogo.IMAGENS_IMPRESSO) {
            boolean banco = imagens.doBancoPorChave(chaveImagemImpresso(tipo, parte)).isPresent();
            String nome = doArquivo == null ? null : "cabecalho".equals(parte) ? doArquivo.getCabecalho() : doArquivo.getRodape();
            if (!banco && !arquivoExiste(nome)) {
                throw new ItemInvalidoException("Envie o " + ("cabecalho".equals(parte) ? "cabeçalho" : "rodapé") + " do impresso " + tipo + " antes de ativá-lo.");
            }
        }
    }

    @Transactional
    public void enviarImagemImpresso(String tipo, String parte, byte[] bytes, String login) {
        String t = tipoValido(tipo);
        if (!ModelosCatalogo.imagemImpressoValida(parte)) throw new ObjetoNaoEncontradoException("Imagem não encontrada.");
        imagens.salvarPorChave(chaveImagemImpresso(t, parte), true, bytes, login);
    }

    @Transactional
    public void restaurarImagemImpresso(String tipo, String parte, String login) {
        String t = tipoValido(tipo);
        if (!ModelosCatalogo.imagemImpressoValida(parte)) throw new ObjetoNaoEncontradoException("Imagem não encontrada.");
        imagens.restaurarPorChave(chaveImagemImpresso(t, parte), login);
    }

    private static String tipoValido(String tipo) {
        if (!ModelosCatalogo.tipoImpressoValido(tipo)) throw new ObjetoNaoEncontradoException("Impresso não encontrado.");
        return tipo.trim().toUpperCase(Locale.ROOT);
    }

    /** Prévia com dados fictícios. relatorio/relatorioSemCliente opcionais permitem ver um layout do catálogo antes de salvar. */
    public byte[] previaImpresso(String tipo, boolean semCliente, String relatorio, String relatorioSemCliente) {
        String t = tipoValido(tipo);
        Set<String> layouts = ModelosCatalogo.layoutsImpresso();
        var item = impressos().impressos().stream().filter(i -> i.tipo().equals(t)).findFirst().orElseThrow();
        String rel = relatorio == null || relatorio.isBlank() ? item.relatorio() : relatorio.trim();
        String relSem = relatorioSemCliente == null || relatorioSemCliente.isBlank() ? (relatorio == null || relatorio.isBlank() ? item.relatorioSemCliente() : rel) : relatorioSemCliente.trim();
        if (rel == null || relSem == null || !layouts.contains(rel) || !layouts.contains(relSem)) throw new ItemInvalidoException("Layout de impresso inexistente neste sistema.");
        var doArquivo = resolver.impressosDoArquivo().getConsignacao().stream().filter(i -> t.equalsIgnoreCase(i.getTipo())).findFirst().orElse(null);
        var imp = new ConfiguracaoEmpresaProperties.ImpressoConsignacao();
        imp.setTipo(t);
        imp.setRotulo(item.rotulo());
        imp.setCabecalho(doArquivo == null ? null : doArquivo.getCabecalho());
        imp.setRodape(doArquivo == null ? null : doArquivo.getRodape());
        imp.setRelatorio(rel);
        imp.setRelatorioSemCliente(relSem);
        return consignacaoService.preencherImpresso(imp, consignacaoService.linhasFicticias(semCliente), semCliente);
    }

    // ---------- comum ----------

    /** Imagem em vigor (banco ou arquivo) para a pré-visualização na tela. */
    public Optional<ConfiguracaoEmpresaService.Imagem> conteudoImagemEtiqueta(String id, String parametro) {
        var c = catalogoEtiqueta(id);
        exigirParametro(c, parametro);
        var banco = imagens.doBancoPorChave(chaveImagemEtiqueta(c.id(), parametro));
        if (banco.isPresent()) return banco.map(b -> new ConfiguracaoEmpresaService.Imagem(b.conteudo(), b.tipo(), b.etag()));
        var efetivo = resolver.getEtiquetas().getModelos().stream().filter(m -> m.getId().equalsIgnoreCase(c.id())).findFirst().orElse(null);
        String arquivo = efetivo != null ? arquivoDe(efetivo, parametro) : c.padrao(parametro);
        if (arquivo == null || arquivo.isBlank()) return Optional.empty();
        try (var in = getClass().getResourceAsStream("/images/" + arquivo)) {
            if (in == null) return Optional.empty();
            byte[] bytes = in.readAllBytes();
            return Optional.of(new ConfiguracaoEmpresaService.Imagem(bytes, ConfiguracaoEmpresaService.tipoDe(arquivo), ConfiguracaoImagemService.sha256(bytes)));
        } catch (java.io.IOException e) {
            return Optional.empty();
        }
    }

    /** Imagem em vigor do cabeçalho/rodapé do impresso: banco > arquivo da pasta de relatórios do servidor (sem imagem em nenhum: vazio). */
    public Optional<ConfiguracaoEmpresaService.Imagem> conteudoImagemImpresso(String tipo, String parte) {
        String t = tipoValido(tipo);
        if (!ModelosCatalogo.imagemImpressoValida(parte)) throw new ObjetoNaoEncontradoException("Imagem não encontrada.");
        var banco = imagens.doBancoPorChave(chaveImagemImpresso(t, parte));
        if (banco.isPresent()) return banco.map(b -> new ConfiguracaoEmpresaService.Imagem(b.conteudo(), b.tipo(), b.etag()));
        var doArquivo = resolver.impressosDoArquivo().getConsignacao().stream().filter(i -> t.equalsIgnoreCase(i.getTipo())).findFirst().orElse(null);
        String nome = doArquivo == null ? null : "cabecalho".equals(parte) ? doArquivo.getCabecalho() : doArquivo.getRodape();
        if (!arquivoExiste(nome)) return Optional.empty();
        try {
            byte[] bytes = Files.readAllBytes(Path.of(relatorioPath, nome));
            return Optional.of(new ConfiguracaoEmpresaService.Imagem(bytes, ConfiguracaoEmpresaService.tipoDe(nome), ConfiguracaoImagemService.sha256(bytes)));
        } catch (java.io.IOException e) {
            return Optional.empty();
        }
    }

    static String validarRotulo(String rotulo) {
        String r = rotulo == null ? "" : rotulo.trim();
        if (r.isEmpty()) throw new ItemInvalidoException("Informe o rótulo.");
        if (r.length() > MAX_ROTULO) throw new ItemInvalidoException("O rótulo deve ter no máximo " + MAX_ROTULO + " caracteres.");
        if (r.chars().anyMatch(Character::isISOControl)) throw new ItemInvalidoException("O rótulo contém caracteres inválidos.");
        return r;
    }

    private UUID usuario(String login) {
        return usuarioRepository.findByUsuario(login).map(u -> u.getId()).orElse(null);
    }

    private void auditar(String chave, String acao, String anterior, String novo, UUID usuarioId) {
        jdbc.update("INSERT INTO configuracao_empresa_auditoria (chave, acao, valor_anterior, valor_novo, alterado_por_id) VALUES (?, ?, ?, ?, ?)",
                chave, acao, anterior, novo, usuarioId);
    }

    private void invalidarAposCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    resolver.invalidar();
                }
            });
        } else {
            resolver.invalidar();
        }
    }
}
