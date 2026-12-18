package com.manager.app.configuracao;

import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.consignacao.TipoRelatorioConsignacao;
import com.manager.app.produto.Produto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

// os dois impressos da consignação continuam gerando com a configuração padrão (arquivos de cabeçalho/rodapé e jasper vindos de app.impressos)
class ImpressosConsignacaoTest {

    @TempDir
    Path pasta;

    private ConsignacaoService servico(ConfiguracaoEmpresaProperties config, Consignacao consignacao) throws Exception {
        byte[] imagem = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
        for (var impresso : config.getImpressos().getConsignacao()) {
            Files.write(pasta.resolve(impresso.getCabecalho()), imagem);
            Files.write(pasta.resolve(impresso.getRodape()), imagem);
        }
        ConsignacaoService servico = mock(ConsignacaoService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(servico, "configuracaoEmpresa", config);
        ReflectionTestUtils.setField(servico, "relatorioPath", pasta.toString());
        doReturn(consignacao).when(servico).findById(1L);
        return servico;
    }

    private static Consignacao consignacao() {
        Produto produto = new Produto();
        produto.setSku("SKU1");
        produto.setNome("Brinco de teste");
        ConsignacaoProduto item = new ConsignacaoProduto();
        item.setProduto(produto);
        item.setQuantidade(2);
        item.setPreco(new BigDecimal("10.00"));
        Consignacao consignacao = new Consignacao();
        consignacao.setProdutos(new java.util.ArrayList<>(List.of(item)));
        return consignacao;
    }

    @Test
    void osDoisImpressosGeramPdfComAConfiguracaoPadrao() throws Exception {
        ConsignacaoService servico = servico(ConfiguracaoTestes.padrao(), consignacao());
        for (TipoRelatorioConsignacao tipo : TipoRelatorioConsignacao.values()) {
            byte[] pdf = servico.gerarRelatorio(1L, tipo);
            assertThat(new String(pdf, 0, 5)).as(tipo.name()).isEqualTo("%PDF-");
        }
    }

    @Test
    void cadaArquivoConfiguradoExisteNoProjeto() {
        for (var impresso : ConfiguracaoTestes.padrao().getImpressos().getConsignacao()) {
            for (boolean semCliente : new boolean[]{false, true}) {
                assertThat(getClass().getResource("/reports/consignacao/" + impresso.relatorioPara(semCliente))).as(impresso.getTipo()).isNotNull();
            }
        }
    }

    // textos impressos pelo relatório da Charme (sem passar pelo PDF)
    private String textos(ConsignacaoService servico, Consignacao consignacao, String jasper, Boolean mostraParametro) throws Exception {
        byte[] imagem = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
        java.util.Map<String, Object> params = new java.util.HashMap<>();
        params.put("cabecalho", new java.io.ByteArrayInputStream(imagem));
        params.put("rodape", new java.io.ByteArrayInputStream(imagem));
        if (mostraParametro != null) params.put("MOSTRA_DATA_CRIACAO", mostraParametro);
        var print = net.sf.jasperreports.engine.JasperFillManager.fillReport(getClass().getResourceAsStream("/reports/consignacao/" + jasper), params,
                new net.sf.jasperreports.engine.data.JRMapCollectionDataSource(servico.dataConsignacao(consignacao)));
        StringBuilder sb = new StringBuilder();
        for (var pagina : print.getPages()) {
            for (var elemento : pagina.getElements()) {
                if (elemento instanceof net.sf.jasperreports.engine.JRPrintText t && t.getFullText() != null) sb.append(t.getFullText()).append('\n');
            }
        }
        return sb.toString();
    }

    private static Consignacao consignacaoCriadaEm() {
        Consignacao c = consignacao();
        c.setCreatedAt(java.time.LocalDateTime.of(2026, 12, 17, 10, 30));
        return c;
    }

    @Test
    void dataDeCriacaoSaiEmDdMMyyNoImpressoSomenteComARegraLigada() throws Exception {
        ConfiguracaoEmpresaProperties ligada = ConfiguracaoTestes.padrao();
        ligada.getRegras().setImpressoMostraDataCriacao(true);
        ConsignacaoService comRegra = servico(ligada, consignacaoCriadaEm());
        ConsignacaoService semRegra = servico(ConfiguracaoTestes.padrao(), consignacaoCriadaEm());
        for (String jasper : List.of("relConsigJoiasCharme.jasper", "relConsigJoiasNovoCharme.jasper")) {
            assertThat(textos(comRegra, consignacaoCriadaEm(), jasper, true)).as(jasper + " ligada").contains("171226");
            assertThat(textos(semRegra, consignacaoCriadaEm(), jasper, false)).as(jasper + " desligada").doesNotContain("171226");
            // sem o parâmetro no relatório (versão anterior do chamador) o impresso da Charme segue sem a data
            assertThat(textos(comRegra, consignacaoCriadaEm(), jasper, null)).as(jasper + " sem parâmetro").doesNotContain("171226");
        }
    }

    @Test
    void impressoSemDatasNaoImprimeNullEGeraPdfComARegraLigadaOuDesligada() throws Exception {
        for (boolean regra : new boolean[]{false, true}) {
            ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.padrao();
            config.getRegras().setImpressoMostraDataCriacao(regra);
            ConsignacaoService servico = servico(config, consignacao());
            for (String jasper : List.of("relConsigJoiasCharme.jasper", "relConsigJoiasNovoCharme.jasper")) {
                // sem as datas, nenhum texto de data sai como "null" (os campos do cliente não fazem parte desta regra)
                assertThat(textos(servico, consignacao(), jasper, regra)).as(jasper).doesNotContain("Data de Entrega").doesNotContain("Entrega: null");
                assertThat(java.util.Arrays.asList(textos(servico, consignacao(), jasper, regra).split("\n"))).as(jasper).doesNotContain("null");
            }
            for (TipoRelatorioConsignacao tipo : TipoRelatorioConsignacao.values()) {
                assertThat(new String(servico.gerarRelatorio(1L, tipo), 0, 5)).isEqualTo("%PDF-");
            }
        }
    }

    @Test
    void dataDeEntregaPreenchidaContinuaImpressaComoAntes() throws Exception {
        Consignacao c = consignacao();
        c.setDataEntrega(java.time.LocalDate.of(2026, 5, 4));
        ConsignacaoService servico = servico(ConfiguracaoTestes.padrao(), c);
        assertThat(textos(servico, c, "relConsigJoiasCharme.jasper", false)).contains("Data de Entrega: 04/05/2026");
    }

    @Test
    void relatoriosDeEtiquetaConfiguradosExistemNoProjeto() {
        for (String perfil : new String[]{"", "beijo"}) {
            for (var modelo : ConfiguracaoTestes.comPerfil(perfil.isEmpty() ? new String[0] : new String[]{perfil}).getEtiquetas().getModelos()) {
                assertThat(getClass().getResource("/reports/etiqueta/" + modelo.getRelatorio())).as(modelo.getId()).isNotNull();
                for (String img : new String[]{modelo.getLogo(), modelo.getRodape(), modelo.getInstagram()}) {
                    if (img != null && !img.isBlank()) assertThat(getClass().getResource("/images/" + img)).as(img).isNotNull();
                }
            }
        }
    }

    @Test
    void tipoSemConfiguracaoRecusaComMensagemFormal() throws Exception {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.padrao();
        ConsignacaoService servico = servico(config, consignacao());
        config.getImpressos().getConsignacao().removeIf(i -> i.getTipo().equals("JOIAS"));
        assertThatThrownBy(() -> servico.gerarRelatorio(1L, TipoRelatorioConsignacao.JOIAS)).hasMessage("Tipo de impresso da consignação não configurado.");
    }
}
