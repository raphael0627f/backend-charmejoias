package com.manager.app.configuracao;

import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.consignacao.TipoRelatorioConsignacao;
import com.manager.app.etiqueta.EtiquetaService;
import com.manager.app.etiqueta.dto.EtiquetaProdutoDTO;
import com.manager.app.etiqueta.dto.EtiquetaRequestDTO;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.shared.TipoItem;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.usuario.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.BeanUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// etapa 2H, fatia F: etiquetas e impressos por tela (modelos do catálogo, tabela vazia = arquivo, banco > arquivo, validações e prévia)
class ModelosPorTelaTest {

    @TempDir
    Path pasta;

    private static ModelosEfetivos.LinhaEtiqueta le(String id, boolean ativo, String rotulo, int ordem, boolean padrao) {
        return new ModelosEfetivos.LinhaEtiqueta(id, ativo, rotulo, ordem, padrao);
    }

    // resolver como na aplicação, com as tabelas de modelos devolvendo as linhas dadas (listas vazias = tabelas vazias)
    private static ConfiguracaoEmpresaResolver resolver(ConfiguracaoEmpresaProperties arquivo, List<ModelosEfetivos.LinhaEtiqueta> etiquetas, List<ModelosEfetivos.LinhaImpresso> impressos) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class, invocation -> {
            if (invocation.getMethod().getName().equals("query") && invocation.getArguments().length == 2 && invocation.getArgument(0) instanceof String sql) {
                if (sql.contains("FROM configuracao_etiqueta_modelo")) return etiquetas;
                if (sql.contains("FROM configuracao_impresso")) return impressos;
                if (invocation.getArgument(1) instanceof org.springframework.jdbc.core.RowMapper) return List.of();
            }
            if (invocation.getMethod().getReturnType() == int.class) return 0;
            return null;
        });
        ConfiguracaoEmpresaResolver r = new ConfiguracaoEmpresaResolver(jdbc);
        BeanUtils.copyProperties(arquivo, r);
        r.afterPropertiesSet();
        return r;
    }

    @Test
    void tabelasVaziasDevolvemOsMesmosObjetosDoArquivo() {
        var arquivo = ConfiguracaoTestes.comPerfil("beijo");
        var r = resolver(arquivo, List.of(), List.of());
        assertThat(r.getEtiquetas()).isSameAs(arquivo.getEtiquetas());
        assertThat(r.getImpressos()).isSameAs(arquivo.getImpressos());
        assertThat(r.etiquetasVemDoBanco()).isFalse();
        assertThat(r.impressosVemDoBanco()).isFalse();
    }

    @Test
    void comLinhasATabelaMandaEOQueNaoEstaFicaInativo() {
        var arquivo = ConfiguracaoTestes.padrao();
        var r = resolver(arquivo, List.of(le("PIMACO", true, "Pimaco da loja", 0, true), le("ANEL", true, null, 1, false), le("BRINCO", false, null, 2, false)), List.of());
        var e = r.getEtiquetas();
        assertThat(e.getModelos()).extracting(ConfiguracaoEmpresaProperties.ModeloEtiqueta::getId).containsExactly("PIMACO", "ANEL");
        assertThat(e.getModelos().get(0).getRotulo()).isEqualTo("Pimaco da loja");
        assertThat(e.getModelos().get(1).getRotulo()).isEqualTo("Anel");
        assertThat(e.getModelos().get(0).getRelatorio()).isEqualTo("relEtiquetaProdutoPimacoBeijo.jasper");
        assertThat(e.getModeloPadrao()).isEqualTo("PIMACO");
        assertThat(e.getModeloLegadoTinta()).isEqualTo("BRINCO");
        assertThat(r.etiquetasVemDoBanco()).isTrue();
        // o arquivo em si não muda
        assertThat(r.etiquetasDoArquivo().getModelos()).hasSize(2);
        // impressos seguem o arquivo enquanto a tabela deles está vazia
        assertThat(r.getImpressos()).isSameAs(arquivo.getImpressos());
    }

    @Test
    void impressosDoBancoTrocamRotuloLayoutEOrdemMantendoOsArquivosDeImagem() {
        var arquivo = ConfiguracaoTestes.padrao();
        var r = resolver(arquivo, List.of(), List.of(
                new ModelosEfetivos.LinhaImpresso("JOIAS", true, "Joias da loja", "relConsigJoiasCharme.jasper", "relConsigJoiasNovoCharme.jasper", 0),
                new ModelosEfetivos.LinhaImpresso("PADRAO", false, "Outro", "relConsigJoiasCharme.jasper", "relConsigJoiasCharme.jasper", 1)));
        var lista = r.getImpressos().getConsignacao();
        assertThat(lista).hasSize(1);
        assertThat(lista.get(0).getTipo()).isEqualTo("JOIAS");
        assertThat(lista.get(0).getRotulo()).isEqualTo("Joias da loja");
        assertThat(lista.get(0).relatorioPara(false)).isEqualTo("relConsigJoiasCharme.jasper");
        assertThat(lista.get(0).getCabecalho()).isEqualTo("cabecalhoBeijo.png");
        assertThat(r.impressoConsignacao("PADRAO")).isNull();
    }

    // ---- serviço de administração: validações ----

    private ConfiguracaoModelosAdminService admin(ConfiguracaoEmpresaResolver r, ConfiguracaoImagemService imagens) {
        var s = new ConfiguracaoModelosAdminService(mock(JdbcTemplate.class), r, imagens, mock(UsuarioRepository.class), mock(EtiquetaService.class), mock(ConsignacaoService.class));
        ReflectionTestUtils.setField(s, "relatorioPath", pasta.toString());
        return s;
    }

    private static ConfiguracaoModelosAdminService.EtiquetaEntrada ee(String id, Boolean ativo, String rotulo) {
        return new ConfiguracaoModelosAdminService.EtiquetaEntrada(id, ativo, rotulo);
    }

    @Test
    void validaEtiquetas() {
        var admin = admin(resolver(ConfiguracaoTestes.padrao(), List.of(), List.of()), mock(ConfiguracaoImagemService.class));
        record Caso(List<ConfiguracaoModelosAdminService.EtiquetaEntrada> modelos, String padrao, String mensagem) {
        }
        List<Caso> casos = List.of(
                new Caso(null, null, "Informe os modelos"),
                new Caso(List.of(ee("INEXISTENTE", true, null)), null, "inexistente"),
                new Caso(List.of(ee("ANEL", true, null), ee("anel", true, null)), null, "mais de uma vez"),
                new Caso(List.of(ee("ANEL", false, null), ee("BRINCO", false, null)), null, "ao menos um"),
                new Caso(List.of(ee("ANEL", true, null), ee("BRINCO", true, null)), "PIMACO", "padrão precisa estar ativo"),
                new Caso(List.of(ee("ANEL", true, null)), "ANEL", "precisa ficar ativo"),
                new Caso(List.of(ee("ANEL", true, "x".repeat(81)), ee("BRINCO", true, null)), "ANEL", "80 caracteres"),
                new Caso(List.of(ee("ANEL", true, "a\u0000b"), ee("BRINCO", true, null)), "ANEL", "inválidos"));
        for (Caso c : casos) {
            assertThatThrownBy(() -> admin.salvarEtiquetas(new ConfiguracaoModelosAdminService.EtiquetasRequest(c.modelos(), c.padrao()), "x"))
                    .as(c.mensagem()).isInstanceOf(ItemInvalidoException.class).hasMessageContaining(c.mensagem());
        }
        // válido (usa só recursos do build)
        admin.salvarEtiquetas(new ConfiguracaoModelosAdminService.EtiquetasRequest(
                List.of(ee("PIMACO", true, "Pimaco"), ee("ANEL", true, null), ee("BRINCO", true, null), ee("ROUPA1", false, null)), "PIMACO"), "x");
    }

    @Test
    void validaImpressos() {
        var admin = admin(resolver(ConfiguracaoTestes.padrao(), List.of(), List.of()), mock(ConfiguracaoImagemService.class));
        var ok = new ConfiguracaoModelosAdminService.ImpressoEntrada("PADRAO", true, "Padrão", "relConsigJoiasCharme.jasper", "relConsigJoiasNovoCharme.jasper");
        // cabeçalho e rodapé do arquivo não existem na pasta do teste e não há imagem no banco: não ativa
        assertThatThrownBy(() -> admin.salvarImpressos(new ConfiguracaoModelosAdminService.ImpressosRequest(List.of(ok)), "x")).hasMessageContaining("Envie o cabeçalho");
        assertThatThrownBy(() -> admin.salvarImpressos(new ConfiguracaoModelosAdminService.ImpressosRequest(List.of(
                new ConfiguracaoModelosAdminService.ImpressoEntrada("OUTRO", true, "x", "relConsigJoiasCharme.jasper", null))), "x")).hasMessageContaining("inexistente");
        assertThatThrownBy(() -> admin.salvarImpressos(new ConfiguracaoModelosAdminService.ImpressosRequest(List.of(
                new ConfiguracaoModelosAdminService.ImpressoEntrada("PADRAO", false, "x", "relConsigJoiasCharme.jasper", null))), "x")).hasMessageContaining("ao menos um");
        assertThatThrownBy(() -> admin.salvarImpressos(new ConfiguracaoModelosAdminService.ImpressosRequest(List.of(
                new ConfiguracaoModelosAdminService.ImpressoEntrada("PADRAO", false, "x", "../../etc/passwd", null))), "x")).hasMessageContaining("Layout");
        assertThatThrownBy(() -> admin.salvarImpressos(new ConfiguracaoModelosAdminService.ImpressosRequest(List.of(
                new ConfiguracaoModelosAdminService.ImpressoEntrada("PADRAO", false, " ", "relConsigJoiasCharme.jasper", null))), "x")).hasMessageContaining("rótulo");
        // com as imagens no banco, ativa
        var imagens = mock(ConfiguracaoImagemService.class);
        when(imagens.doBancoPorChave(anyString())).thenReturn(Optional.of(new ConfiguracaoImagemService.Imagem(new byte[1], "image/png", "e", 1, 1, 1, null, null)));
        admin(resolver(ConfiguracaoTestes.padrao(), List.of(), List.of()), imagens)
                .salvarImpressos(new ConfiguracaoModelosAdminService.ImpressosRequest(List.of(ok)), "x");
    }

    @Test
    void catalogoFechado() {
        assertThat(ModelosCatalogo.layoutsImpresso()).contains("relConsigJoiasCharme.jasper", "relConsigSexShop.jasper").allMatch(n -> n.endsWith(".jasper"));
        assertThat(ModelosCatalogo.etiqueta("pimaco")).isPresent();
        assertThat(ModelosCatalogo.etiqueta("../x")).isEmpty();
        for (var e : ModelosCatalogo.ETIQUETAS) {
            assertThat(getClass().getResource("/reports/etiqueta/" + e.relatorio())).as(e.id()).isNotNull();
            for (String p : List.of("logo", "rodape", "instagram")) {
                if (e.aceita(p)) assertThat(getClass().getResource("/images/" + e.padrao(p))).as(e.id() + p).isNotNull();
            }
        }
        for (String l : ModelosCatalogo.layoutsImpresso()) assertThat(getClass().getResource("/reports/consignacao/" + l)).isNotNull();
    }

    // ---- PDFs: configurar muda só o esperado ----

    @Test
    void padraoEOrdemConfiguradosValemENadaAlemDisso() throws Exception {
        UUID id = UUID.randomUUID();
        ProdutoService produtos = mock(ProdutoService.class);
        Produto p = new Produto();
        p.setId(id);
        p.setNome("Produto de teste");
        p.setSku("SKU-001");
        p.setPrecoVenda(new BigDecimal("59.90"));
        when(produtos.findById(id)).thenReturn(p);
        EtiquetaProdutoDTO item = new EtiquetaProdutoDTO();
        item.setProdutoId(id);
        item.setQuantidade(3);
        java.util.function.Function<String, EtiquetaRequestDTO> req = modelo -> {
            EtiquetaRequestDTO r = new EtiquetaRequestDTO();
            r.setInicio(1);
            r.setTipo(TipoItem.PRODUTO);
            r.setModelo(modelo);
            r.setProdutos(List.of(item));
            return r;
        };
        var arquivo = ConfiguracaoTestes.padrao();
        var semBanco = new EtiquetaService(produtos, resolver(arquivo, List.of(), List.of()));
        var comBanco = new EtiquetaService(produtos, resolver(arquivo, List.of(le("PIMACO", true, "Pimaco", 0, true), le("ANEL", true, "Meu anel", 1, false), le("BRINCO", true, null, 2, false)), List.of()));
        // sem modelo na requisição vale o padrão configurado (Pimaco), que é o mesmo PDF do Pimaco pedido explicitamente
        assertThat(RegressaoPdfsDumpTest.normalizar(comBanco.gerarRelatorio(req.apply(null)))).isEqualTo(RegressaoPdfsDumpTest.normalizar(comBanco.gerarRelatorio(req.apply("PIMACO"))));
        // o Anel (mudou só o rótulo/ordem) continua exatamente o mesmo PDF de antes
        assertThat(RegressaoPdfsDumpTest.normalizar(comBanco.gerarRelatorio(req.apply("ANEL")))).isEqualTo(RegressaoPdfsDumpTest.normalizar(semBanco.gerarRelatorio(req.apply("ANEL"))));
        // modelo desativado deixa de ser aceito
        var soAnel = new EtiquetaService(produtos, resolver(arquivo, List.of(le("ANEL", true, null, 0, true), le("BRINCO", true, null, 1, false)), List.of()));
        assertThatThrownBy(() -> soAnel.gerarRelatorio(req.apply("PIMACO"))).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("não configurado");
    }

    private ConsignacaoService consignacao(ConfiguracaoEmpresaProperties config, ConfiguracaoImagemService imagens, boolean arquivosNaPasta) throws Exception {
        byte[] img = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
        if (arquivosNaPasta) {
            for (var i : ConfiguracaoTestes.padrao().getImpressos().getConsignacao()) {
                Files.write(pasta.resolve(i.getCabecalho()), img);
                Files.write(pasta.resolve(i.getRodape()), img);
            }
        }
        ConsignacaoService s = mock(ConsignacaoService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(s, "configuracaoEmpresa", config);
        ReflectionTestUtils.setField(s, "relatorioPath", pasta.toString());
        if (imagens != null) s.setImagensBanco(imagens);
        Produto produto = new Produto();
        produto.setSku("SKU1");
        produto.setNome("Brinco de teste");
        ConsignacaoProduto item = new ConsignacaoProduto();
        item.setProduto(produto);
        item.setQuantidade(2);
        item.setPreco(new BigDecimal("10.00"));
        Consignacao c = new Consignacao();
        c.setProdutos(new ArrayList<>(List.of(item)));
        doReturn(c).when(s).findById(1L);
        return s;
    }

    private static byte[] pngSintetico(int w, int h, int cor) throws Exception {
        var img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) img.setRGB(x, y, cor);
        var o = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", o);
        return o.toByteArray();
    }

    @Test
    void cabecalhoDoBancoSubstituiOArquivoEPermiteImprimirSemOArquivoNaPasta() throws Exception {
        var imagens = mock(ConfiguracaoImagemService.class);
        when(imagens.doBancoPorChave(anyString())).thenReturn(Optional.empty());
        var config = resolver(ConfiguracaoTestes.padrao(), List.of(), List.of());
        byte[] antes = RegressaoPdfsDumpTest.normalizar(consignacao(config, imagens, true).gerarRelatorio(1L, TipoRelatorioConsignacao.PADRAO)).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        // tabela de imagens vazia: idêntico ao sem o serviço de imagens
        byte[] semServico = RegressaoPdfsDumpTest.normalizar(consignacao(config, null, true).gerarRelatorio(1L, TipoRelatorioConsignacao.PADRAO)).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        assertThat(antes).isEqualTo(semServico);
        // cabeçalho enviado pela tela: o PDF muda
        byte[] enviada = pngSintetico(300, 80, 0x336699);
        when(imagens.doBancoPorChave("imagens.impresso.PADRAO.cabecalho")).thenReturn(Optional.of(new ConfiguracaoImagemService.Imagem(enviada, "image/png", "e", 300, 80, enviada.length, null, null)));
        byte[] depois = RegressaoPdfsDumpTest.normalizar(consignacao(config, imagens, true).gerarRelatorio(1L, TipoRelatorioConsignacao.PADRAO)).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        assertThat(depois).isNotEqualTo(antes);
        // o outro tipo (sem imagem no banco) não muda
        byte[] joiasAntes = RegressaoPdfsDumpTest.normalizar(consignacao(config, null, true).gerarRelatorio(1L, TipoRelatorioConsignacao.JOIAS)).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] joiasDepois = RegressaoPdfsDumpTest.normalizar(consignacao(config, imagens, true).gerarRelatorio(1L, TipoRelatorioConsignacao.JOIAS)).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        assertThat(joiasDepois).isEqualTo(joiasAntes);
    }

    @Test
    void semArquivoNemImagemNoBancoARecusaContinuaFormal() throws Exception {
        var imagens = mock(ConfiguracaoImagemService.class);
        when(imagens.doBancoPorChave(anyString())).thenReturn(Optional.empty());
        var s = consignacao(resolver(ConfiguracaoTestes.padrao(), List.of(), List.of()), imagens, false);
        assertThatThrownBy(() -> s.gerarRelatorio(1L, TipoRelatorioConsignacao.PADRAO)).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("Imagem do impresso não encontrada");
    }

    @Test
    void previaComDadosFicticiosGeraPdfDeTodosOsModelosELayouts() throws Exception {
        for (String perfil : new String[]{"", "beijo"}) {
            var config = resolver(ConfiguracaoTestes.comPerfil(perfil.isEmpty() ? new String[0] : new String[]{perfil}), List.of(), List.of());
            UUID id = UUID.randomUUID();
            var etiquetaService = new EtiquetaService(mock(ProdutoService.class), config);
            for (var m : ModelosCatalogo.ETIQUETAS) {
                byte[] pdf = etiquetaService.gerarPrevia(m);
                assertThat(new String(pdf, 0, 5)).as(perfil + m.id()).isEqualTo("%PDF-");
            }
            // layouts do catálogo, com e sem cliente, pelo mesmo caminho do impresso (cabeçalho/rodapé de imagem do projeto)
            var servico = consignacao(config, null, true);
            for (String layout : ModelosCatalogo.layoutsImpresso()) {
                for (boolean semCliente : new boolean[]{false, true}) {
                    var imp = new ConfiguracaoEmpresaProperties.ImpressoConsignacao();
                    imp.setTipo("PADRAO");
                    imp.setCabecalho(ConfiguracaoTestes.padrao().getImpressos().getConsignacao().get(0).getCabecalho());
                    imp.setRodape(ConfiguracaoTestes.padrao().getImpressos().getConsignacao().get(0).getRodape());
                    imp.setRelatorio(layout);
                    imp.setRelatorioSemCliente(layout);
                    var linhas = servico.linhasFicticias(semCliente);
                    // somente texto fictício: nenhum dado de pessoa real
                    assertThat(linhas.toString()).doesNotContain("@");
                    assertThat(linhas.toString().toLowerCase()).contains("exemplo");
                    byte[] pdf = servico.preencherImpresso(imp, linhas, semCliente);
                    assertThat(new String(pdf, 0, 5)).as(perfil + layout).isEqualTo("%PDF-");
                }
            }
        }
    }
}
