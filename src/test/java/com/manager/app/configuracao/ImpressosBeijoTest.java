package com.manager.app.configuracao;

import com.manager.app.cliente.Cliente;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.consignacao.TipoRelatorioConsignacao;
import com.manager.app.produto.Produto;
import com.manager.app.shared.exception.ItemInvalidoException;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

// impressos da Beijo (Sex Shop e Semi Joias) pelo perfil "beijo"; a Charme segue com os seus dois (ImpressosConsignacaoTest)
class ImpressosBeijoTest {

    @TempDir
    Path pasta;

    private ConsignacaoService servico(ConfiguracaoEmpresaProperties config, Consignacao consignacao, boolean comImagens) throws Exception {
        if (comImagens) {
            byte[] imagem = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
            for (var impresso : config.getImpressos().getConsignacao()) {
                Files.write(pasta.resolve(impresso.getCabecalho()), imagem);
                Files.write(pasta.resolve(impresso.getRodape()), imagem);
            }
        }
        ConsignacaoService servico = mock(ConsignacaoService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(servico, "configuracaoEmpresa", config);
        ReflectionTestUtils.setField(servico, "relatorioPath", pasta.toString());
        doReturn(consignacao).when(servico).findById(1L);
        return servico;
    }

    private static Consignacao consignacao(boolean comCliente) {
        Produto produto = new Produto();
        produto.setSku("SKU1");
        produto.setNome("Produto de teste");
        ConsignacaoProduto item = new ConsignacaoProduto();
        item.setProduto(produto);
        item.setQuantidade(2);
        item.setPreco(new BigDecimal("10.00"));
        Consignacao c = new Consignacao();
        c.setId(77L);
        c.setCreatedAt(LocalDateTime.of(2026, 12, 17, 10, 30));
        c.setProdutos(new java.util.ArrayList<>(List.of(item)));
        if (comCliente) {
            Cliente cliente = new Cliente();
            cliente.setCodigo("C1");
            cliente.setNome("Cliente de teste");
            c.setCliente(cliente);
        }
        return c;
    }

    private String textos(ConsignacaoService servico, Consignacao consignacao, String jasper, boolean mostraData) throws Exception {
        byte[] imagem = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
        Map<String, Object> params = new HashMap<>();
        params.put("cabecalho", new java.io.ByteArrayInputStream(imagem));
        params.put("rodape", new java.io.ByteArrayInputStream(imagem));
        params.put("MOSTRA_DATA_CRIACAO", mostraData);
        var print = JasperFillManager.fillReport(getClass().getResourceAsStream("/reports/consignacao/" + jasper), params,
                new JRMapCollectionDataSource(servico.dataConsignacao(consignacao)));
        StringBuilder sb = new StringBuilder();
        for (var pagina : print.getPages()) {
            for (var e : pagina.getElements()) {
                if (e instanceof JRPrintText t && t.getFullText() != null) sb.append(t.getFullText()).append('\n');
            }
        }
        return sb.toString();
    }

    private void amostra(String nome, byte[] pdf) throws Exception {
        String dir = System.getenv("IMPRESSOS_AMOSTRAS");
        if (dir == null || dir.isBlank()) return;
        Files.createDirectories(Path.of(dir));
        Files.write(Path.of(dir, nome + ".pdf"), pdf);
    }

    @Test
    void listaDoPerfilBeijoTrazSomenteSexShopESemiJoiasNessaOrdem() {
        ConfiguracaoEmpresaProperties beijo = ConfiguracaoTestes.comPerfil("beijo");
        var dto = new ConfiguracaoEmpresaService(beijo, new org.springframework.core.io.DefaultResourceLoader()).obter().impressosConsignacao();
        assertThat(dto).extracting(i -> i.tipo() + "|" + i.rotulo()).containsExactly("PADRAO|Sex Shop", "JOIAS|Semi Joias");
        // nenhuma entrada da Charme sobra misturada
        assertThat(beijo.getImpressos().getConsignacao()).extracting(i -> i.getCabecalho() + "|" + i.getRelatorio() + "|" + i.getRelatorioSemCliente())
                .containsExactly("cabecalhoSexShop.png|relConsigSexShop.jasper|relConsigNovoSexShop.jasper",
                        "cabecalhoSemiJoias.png|relConsigSemiJoias.jasper|relConsigNovoSemiJoias.jasper");
        // a Charme não muda
        assertThat(new ConfiguracaoEmpresaService(ConfiguracaoTestes.padrao(), new org.springframework.core.io.DefaultResourceLoader()).obter().impressosConsignacao())
                .extracting(i -> i.tipo() + "|" + i.rotulo()).containsExactly("PADRAO|Charme Jóias", "JOIAS|Beijo Semi-Joias");
    }

    @Test
    void osQuatroRelatoriosDaBeijoGeramPdfComESemClienteComARegraDaDataLigadaOuDesligada() throws Exception {
        for (boolean regra : new boolean[]{false, true}) {
            ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.comPerfil("beijo");
            config.getRegras().setImpressoMostraDataCriacao(regra);
            for (boolean comCliente : new boolean[]{true, false}) {
                ConsignacaoService s = servico(config, consignacao(comCliente), true);
                for (TipoRelatorioConsignacao tipo : TipoRelatorioConsignacao.values()) {
                    byte[] pdf = s.gerarRelatorio(1L, tipo);
                    assertThat(new String(pdf, 0, 5)).as(tipo + " cliente=" + comCliente + " regra=" + regra).isEqualTo("%PDF-");
                    amostra("beijo-" + tipo + (comCliente ? "-com-cliente" : "-sem-cliente") + (regra ? "-data-ligada" : "-data-desligada"), pdf);
                }
            }
        }
    }

    @Test
    void dataDeCriacaoSoNoSexShopEComARegraLigadaENuncaOTextoNull() throws Exception {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.comPerfil("beijo");
        for (boolean comCliente : new boolean[]{true, false}) {
            Consignacao c = consignacao(comCliente);
            ConsignacaoService ligada = servico(configComRegra(true), c, true);
            ConsignacaoService desligada = servico(configComRegra(false), c, true);
            String sexShop = comCliente ? "relConsigSexShop.jasper" : "relConsigNovoSexShop.jasper";
            String semi = comCliente ? "relConsigSemiJoias.jasper" : "relConsigNovoSemiJoias.jasper";
            assertThat(textos(ligada, c, sexShop, true)).contains("171226");
            String desl = textos(desligada, c, sexShop, false);
            assertThat(desl).doesNotContain("171226");
            assertThat(linhasCom(desl, "KIT")).isNotEmpty().noneMatch(l -> l.contains("null"));
            // sem a data (consignação ainda sem createdAt) também não aparece "null" com a regra ligada
            Consignacao semData = consignacao(comCliente);
            semData.setCreatedAt(null);
            assertThat(linhasCom(textos(ligada, semData, sexShop, true), "KIT")).isNotEmpty().noneMatch(l -> l.contains("null"));
            // Semi Joias nunca mostra a data de criação
            assertThat(textos(ligada, c, semi, true)).doesNotContain("171226");
            assertThat(linhasCom(textos(ligada, c, semi, true), "KIT")).noneMatch(l -> l.contains("null"));
        }
    }

    private ConfiguracaoEmpresaProperties configComRegra(boolean regra) {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.comPerfil("beijo");
        config.getRegras().setImpressoMostraDataCriacao(regra);
        return config;
    }

    private static List<String> linhasCom(String texto, String trecho) {
        return java.util.Arrays.stream(texto.split("\n")).filter(l -> l.contains(trecho)).toList();
    }

    @Test
    void imagemDeCabecalhoOuRodapeAusenteRecusaSoEsseImpressoComMensagemFormal() throws Exception {
        ConfiguracaoEmpresaProperties beijo = ConfiguracaoTestes.comPerfil("beijo");
        ConsignacaoService semImagens = servico(beijo, consignacao(true), false);
        assertThatThrownBy(() -> semImagens.gerarRelatorio(1L, TipoRelatorioConsignacao.PADRAO))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("Imagem do impresso não encontrada na pasta de relatórios do servidor: cabecalhoSexShop.png.");
        // só o rodapé faltando
        Files.write(pasta.resolve("cabecalhoSemiJoias.png"), getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes());
        assertThatThrownBy(() -> semImagens.gerarRelatorio(1L, TipoRelatorioConsignacao.JOIAS)).isInstanceOf(ItemInvalidoException.class)
                .hasMessageContaining("rodapeSemiJoias.png");
        // os dois impressos da Charme também recusam com a mesma mensagem, sem derrubar o restante
        ConsignacaoService charmeSemImagens = servico(ConfiguracaoTestes.padrao(), consignacao(true), false);
        assertThatThrownBy(() -> charmeSemImagens.gerarRelatorio(1L, TipoRelatorioConsignacao.PADRAO)).isInstanceOf(ItemInvalidoException.class)
                .hasMessageContaining("cabecalhoCharme.png");
    }
}
