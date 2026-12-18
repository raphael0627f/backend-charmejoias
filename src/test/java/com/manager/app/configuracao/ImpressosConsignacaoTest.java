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

    @Test
    void relatoriosDeEtiquetaConfiguradosExistemNoProjeto() {
        var etiqueta = ConfiguracaoTestes.padrao().getImpressos().getEtiqueta();
        assertThat(getClass().getResource("/reports/etiqueta/" + etiqueta.getTinta())).isNotNull();
        assertThat(getClass().getResource("/reports/etiqueta/" + etiqueta.getPadrao())).isNotNull();
    }

    @Test
    void tipoSemConfiguracaoRecusaComMensagemFormal() throws Exception {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.padrao();
        ConsignacaoService servico = servico(config, consignacao());
        config.getImpressos().getConsignacao().removeIf(i -> i.getTipo().equals("JOIAS"));
        assertThatThrownBy(() -> servico.gerarRelatorio(1L, TipoRelatorioConsignacao.JOIAS)).hasMessage("Tipo de impresso da consignação não configurado.");
    }
}
