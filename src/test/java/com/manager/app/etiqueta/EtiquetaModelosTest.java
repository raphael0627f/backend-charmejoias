package com.manager.app.etiqueta;

import com.manager.app.configuracao.ConfiguracaoEmpresaProperties;
import com.manager.app.configuracao.ConfiguracaoTestes;
import com.manager.app.etiqueta.dto.EtiquetaDTO;
import com.manager.app.etiqueta.dto.EtiquetaProdutoDTO;
import com.manager.app.etiqueta.dto.EtiquetaRequestDTO;
import com.manager.app.joia.JoiaService;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.shared.TipoItem;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EtiquetaModelosTest {

    private final UUID produtoId = UUID.randomUUID();

    private EtiquetaService servico(ConfiguracaoEmpresaProperties config) {
        ProdutoService produtos = mock(ProdutoService.class);
        Produto p = new Produto();
        p.setId(produtoId);
        p.setNome("Produto de teste");
        p.setSku("SKU-001");
        p.setReferencia("REF-001");
        p.setPrecoVenda(new BigDecimal("59.90"));
        when(produtos.findById(produtoId)).thenReturn(p);
        return new EtiquetaService(produtos, mock(JoiaService.class), config);
    }

    private EtiquetaRequestDTO requisicao(String modelo, Impressora impressora, String tamanho) {
        EtiquetaProdutoDTO item = new EtiquetaProdutoDTO();
        item.setProdutoId(produtoId);
        item.setQuantidade(4);
        item.setTamanho(tamanho);
        EtiquetaRequestDTO r = new EtiquetaRequestDTO();
        r.setInicio(1);
        r.setTipo(TipoItem.PRODUTO);
        r.setModelo(modelo);
        r.setImpressora(impressora);
        r.setProdutos(List.of(item));
        return r;
    }

    private static boolean ehPdf(byte[] b) {
        return b != null && b.length > 500 && new String(b, 0, 5).equals("%PDF-");
    }

    private void amostra(String perfil, String modelo, String sufixo, byte[] pdf) throws Exception {
        String pasta = System.getenv("ETIQUETA_AMOSTRAS");
        if (pasta == null || pasta.isBlank()) return;
        Path destino = Path.of(pasta, perfil);
        Files.createDirectories(destino);
        Files.write(destino.resolve(modelo + sufixo + ".pdf"), pdf);
    }

    @Test
    void charmeGeraBrincoEAnelPorModeloEPeloCampoLegadoImpressora() throws Exception {
        EtiquetaService s = servico(ConfiguracaoTestes.padrao());
        for (String modelo : List.of("BRINCO", "ANEL")) {
            byte[] pdf = s.gerarRelatorio(requisicao(modelo, null, null));
            assertThat(ehPdf(pdf)).as(modelo).isTrue();
            amostra("charme", modelo, "", pdf);
        }
        // legado: TINTA = Brinco; as demais = Anel (mesmos bytes úteis que o modelo equivalente: mesmo relatório)
        for (Impressora imp : Impressora.values()) {
            String esperado = imp == Impressora.TINTA ? "BRINCO" : "ANEL";
            byte[] legado = s.gerarRelatorio(requisicao(null, imp, null));
            byte[] novo = s.gerarRelatorio(requisicao(esperado, null, null));
            assertThat(ehPdf(legado)).as(imp.name()).isTrue();
            assertThat(legado.length).as(imp.name()).isBetween(novo.length - 200, novo.length + 200);
        }
        // sem modelo nem impressora: modelo padrão
        assertThat(ehPdf(s.gerarRelatorio(requisicao(null, null, null)))).isTrue();
    }

    @Test
    void beijoGeraCadaModeloComESemTamanho() throws Exception {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.comPerfil("beijo");
        EtiquetaService s = servico(config);
        for (var modelo : config.getEtiquetas().getModelos()) {
            byte[] sem = s.gerarRelatorio(requisicao(modelo.getId(), null, null));
            byte[] com = s.gerarRelatorio(requisicao(modelo.getId(), null, "pp"));
            assertThat(ehPdf(sem)).as(modelo.getId()).isTrue();
            assertThat(ehPdf(com)).as(modelo.getId() + " com tamanho").isTrue();
            amostra("beijo", modelo.getId(), "", sem);
            amostra("beijo", modelo.getId(), "-tamanho", com);
        }
    }

    // a fonte é proprietária e não está no repositório: usa a pasta indicada em FONTES_TESTE ou, no Windows, copia comic*.ttf de C:\Windows\Fonts
    private static Path pastaDeFontes() throws Exception {
        String indicada = System.getenv("FONTES_TESTE");
        if (indicada != null && !indicada.isBlank()) return Path.of(indicada);
        Path origem = Path.of("C:/Windows/Fonts");
        String[][] nomes = {{"comic.ttf", "ComicSansMS.ttf"}, {"comicbd.ttf", "ComicSansMS-Bold.ttf"}, {"comici.ttf", "ComicSansMS-Italic.ttf"}, {"comicz.ttf", "ComicSansMS-BoldItalic.ttf"}};
        Path destino = Files.createTempDirectory("fontes-teste");
        for (String[] n : nomes) {
            if (!Files.isRegularFile(origem.resolve(n[0]))) return null;
            Files.copy(origem.resolve(n[0]), destino.resolve(n[1]));
        }
        return destino;
    }

    @Test
    void registrarFontesSemPastaOuComPastaVaziaNaoQuebra() throws Exception {
        assertThat(FontesRelatorio.registrar(Path.of("pasta-que-nao-existe-xyz"))).isFalse();
        assertThat(FontesRelatorio.registrar(Files.createTempDirectory("vazia"))).isFalse();
        new FontesRelatorio("pasta-que-nao-existe-xyz").iniciar();
    }

    @Test
    void lingerieDaBeijoUsaTamanhoFonteLogoRodapeEInstagram() throws Exception {
        Path fontes = pastaDeFontes();
        org.junit.jupiter.api.Assumptions.assumeTrue(fontes != null, "Comic Sans indisponível neste ambiente");
        assertThat(FontesRelatorio.registrar(fontes)).isTrue();
        EtiquetaService s = servico(ConfiguracaoTestes.comPerfil("beijo"));
        byte[] pdf = s.gerarRelatorio(requisicao("ROUPA1", null, "gg"));
        assertThat(ehPdf(pdf)).isTrue();
        assertThat(new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1)).contains("ComicSans");
        amostra("beijo", "ROUPA1-lingerie-tamanho-GG", "", pdf);
    }

    @Test
    @SuppressWarnings("unchecked")
    void etiquetaImprimeSkuPorPadraoEReferenciaQuandoARegraEstaLigada() {
        List<EtiquetaDTO> charme = (List<EtiquetaDTO>) ReflectionTestUtils.invokeMethod(servico(ConfiguracaoTestes.padrao()), "dataEtiqueta", requisicao("ANEL", null, null), false);
        assertThat(charme).extracting(EtiquetaDTO::getSku).containsOnly("SKU-001");
        assertThat(charme).extracting(EtiquetaDTO::getCodigoBarras).containsOnly("SKU-001");
        List<EtiquetaDTO> beijo = (List<EtiquetaDTO>) ReflectionTestUtils.invokeMethod(servico(ConfiguracaoTestes.comPerfil("beijo")), "dataEtiqueta", requisicao("ANEL", null, null), false);
        assertThat(beijo).extracting(EtiquetaDTO::getSku).containsOnly("REF-001");
        // o código de barras continua sendo o SKU (a regra só troca o texto impresso)
        assertThat(beijo).extracting(EtiquetaDTO::getCodigoBarras).containsOnly("SKU-001");
    }

    @Test
    void tamanhoSaiEmMaiusculoSoNosModelosQueUsamTamanho() {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.comPerfil("beijo");
        EtiquetaService s = servico(config);
        @SuppressWarnings("unchecked")
        List<EtiquetaDTO> usa = (List<EtiquetaDTO>) ReflectionTestUtils.invokeMethod(s, "dataEtiqueta", requisicao("ROUPA1", null, " pp "), true);
        assertThat(usa).extracting(EtiquetaDTO::getTamanho).containsOnly("PP");
        @SuppressWarnings("unchecked")
        List<EtiquetaDTO> naoUsa = (List<EtiquetaDTO>) ReflectionTestUtils.invokeMethod(s, "dataEtiqueta", requisicao("ROUPA1", null, "pp"), false);
        assertThat(naoUsa).extracting(EtiquetaDTO::getTamanho).containsOnlyNulls();
    }

    @Test
    void modeloInexistenteRecusaComMensagemFormal() {
        EtiquetaService s = servico(ConfiguracaoTestes.padrao());
        assertThatThrownBy(() -> s.gerarRelatorio(requisicao("INEXISTENTE", null, null)))
                .isInstanceOf(ItemInvalidoException.class).hasMessage("Modelo de etiqueta não configurado: INEXISTENTE.");
        // modelo da Beijo não existe na Charme
        assertThatThrownBy(() -> s.gerarRelatorio(requisicao("COSMETICO1", null, null))).isInstanceOf(ItemInvalidoException.class);
    }
}
