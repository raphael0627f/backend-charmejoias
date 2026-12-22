package com.manager.app.acertojoia;

import com.manager.app.cliente.Cliente;
import com.manager.app.configuracao.ConfiguracaoEmpresaProperties;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.produto.Produto;
import net.sf.jasperreports.engine.JRPrintImage;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperPrintManager;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// datas nos impressos Semijoias/Sex Shop e páginas do acerto de joia no desenho da Beijo (dados fictícios).
// IMPRESSOS_AMOSTRAS grava PDF/PNG para conferência; IMAGENS_IMPRESSO troca as imagens de teste pelas da instalação
class ImpressosBeijoTest {

    @TempDir Path temporario;

    private static ConfiguracaoEmpresaProperties beijo() throws Exception {
        var arquivo = PropertiesLoaderUtils.loadAllProperties("application-beijo.properties");
        Map<String, String> mapa = new HashMap<>();
        arquivo.stringPropertyNames().stream().filter(k -> k.startsWith("app.impressos.") || k.startsWith("app.regras."))
                .filter(k -> !arquivo.getProperty(k).contains("${")).forEach(k -> mapa.put(k, arquivo.getProperty(k)));
        return new Binder(new MapConfigurationPropertySource(mapa)).bind("app", ConfiguracaoEmpresaProperties.class).get();
    }

    private static <T> T comDependenciasFalsas(Class<T> classe, Object... reais) throws Exception {
        var construtor = classe.getDeclaredConstructors()[0];
        Object[] args = java.util.Arrays.stream(construtor.getParameterTypes())
                .map(tipo -> java.util.Arrays.stream(reais).filter(tipo::isInstance).findFirst().orElseGet(() -> Mockito.mock(tipo))).toArray();
        return classe.cast(construtor.newInstance(args));
    }

    private ConsignacaoService consignacaoService(ConfiguracaoEmpresaProperties configuracao) throws Exception {
        String imagens = System.getenv("IMAGENS_IMPRESSO");
        if (imagens == null) {
            byte[] logo = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
            for (String nome : List.of("cabecalhoSemiJoias.png", "rodapeSemiJoias.png", "cabecalhoSexShop.png", "rodapeSexShop.png")) {
                Files.write(temporario.resolve(nome), logo);
            }
            imagens = temporario.toString();
        }
        var service = comDependenciasFalsas(ConsignacaoService.class, configuracao);
        ReflectionTestUtils.setField(service, "relatorioPath", imagens);
        return service;
    }

    private static Consignacao consignacao(boolean comCliente) {
        var consignacao = new Consignacao();
        consignacao.setId(1234L);
        consignacao.setDataEntrega(LocalDate.of(2026, 3, 7));
        consignacao.setDataAcertoConsignacao(LocalDate.of(2026, 4, 25));
        consignacao.setCreatedAt(LocalDate.of(2026, 3, 1).atStartOfDay());
        if (comCliente) {
            var cliente = new Cliente();
            cliente.setNome("Cliente Fictícia de Exemplo");
            cliente.setCodigo("0001");
            consignacao.setCliente(cliente);
        }
        for (int i = 1; i <= 24; i++) {
            var produto = new Produto();
            produto.setNome("Peça de exemplo " + i);
            produto.setSku("10" + i);
            var item = new ConsignacaoProduto();
            item.setProduto(produto);
            item.setQuantidade(2);
            item.setPreco(new BigDecimal("39.90"));
            item.setExtra(i > 21);
            consignacao.adicionarProduto(item);
        }
        return consignacao;
    }

    private static List<String> textos(JasperPrint print) {
        List<String> textos = new ArrayList<>();
        print.getPages().forEach(p -> p.getElements().forEach(e -> {
            if (e instanceof JRPrintText t && t.getFullText() != null) textos.add(t.getFullText());
        }));
        return textos;
    }

    private static void conferir(String nome, JasperPrint print) throws Exception {
        assertThat(textos(print)).as(nome).noneMatch(t -> t.contains("null")).anyMatch(t -> t.contains("Extra"));
        assertThat(print.getPages().stream().flatMap(p -> p.getElements().stream()).filter(e -> e instanceof JRPrintImage).count()).as(nome).isPositive();
        String dir = System.getenv("IMPRESSOS_AMOSTRAS");
        if (dir == null) return;
        Files.createDirectories(Path.of(dir));
        Files.write(Path.of(dir, nome + ".pdf"), JasperExportManager.exportReportToPdf(print));
        for (int i = 0; i < print.getPages().size(); i++) {
            ImageIO.write((BufferedImage) JasperPrintManager.printPageToImage(print, i, 1.5f), "png", new File(dir, nome + "-" + (i + 1) + ".png"));
        }
    }

    @Test
    void impressosDeConsignacaoTrazemAsDatasDeAcertoEDeEntrega() throws Exception {
        var service = consignacaoService(beijo());
        for (String relatorio : List.of("relConsigSemiJoias", "relConsigNovoSemiJoias", "relConsigSexShop", "relConsigNovoSexShop")) {
            boolean comCliente = !relatorio.contains("Novo");
            var impresso = beijo().impressoConsignacao(relatorio.contains("SexShop") ? "PADRAO" : "JOIAS");
            var pdf = service.preencherImpresso(impresso, service.dataConsignacao(consignacao(comCliente)), !comCliente);
            assertThat(pdf).isNotEmpty();
            Map<String, Object> params = new HashMap<>();
            params.put("MOSTRA_DATA_CRIACAO", true);
            params.put("cabecalho", ReflectionTestUtils.invokeMethod(service, "imagemDoImpresso", impresso, "cabecalho", impresso.getCabecalho()));
            params.put("rodape", ReflectionTestUtils.invokeMethod(service, "imagemDoImpresso", impresso, "rodape", impresso.getRodape()));
            JasperPrint print = JasperFillManager.fillReport(getClass().getResourceAsStream("/reports/consignacao/" + relatorio + ".jasper"),
                    params, new JRMapCollectionDataSource(service.dataConsignacao(consignacao(comCliente))));
            assertThat(textos(print)).as(relatorio).contains("25    04   26", "Data de Entrega: 07/03/2026");
            conferir(relatorio, print);
        }
    }

    @Test
    void acertoDaBeijoUsaOsLayoutsConfiguradosComOLogo() throws Exception {
        var configuracao = beijo();
        var service = comDependenciasFalsas(AcertoJoiaService.class, configuracao);
        for (boolean comCliente : new boolean[]{true, false}) {
            var linhas = consignacaoService(configuracao).dataConsignacao(consignacao(comCliente));
            JasperPrint print = service.paginaConsignacao(!comCliente, new JRMapCollectionDataSource(linhas));
            assertThat(print.getName()).startsWith(comCliente ? "relAcertoConsigSemiJoias" : "relAcertoConsigNovoSemiJoias");
            conferir(comCliente ? "acerto-com-cliente" : "acerto-sem-cliente", print);
        }
    }

    @Test
    void semConfiguracaoOAcertoContinuaNoRelAcertoPadrao() throws Exception {
        var configuracao = new ConfiguracaoEmpresaProperties();
        var service = comDependenciasFalsas(AcertoJoiaService.class, configuracao);
        var linhas = consignacaoService(beijo()).dataConsignacao(consignacao(true));
        assertThat(service.paginaConsignacao(false, new JRMapCollectionDataSource(linhas)).getName()).doesNotStartWith("relAcertoConsig");
    }

    @Test
    void etiquetaLingerieSaiComTamanhoESku() throws Exception {
        List<com.manager.app.etiqueta.dto.EtiquetaDTO> etiquetas = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            var etiqueta = new com.manager.app.etiqueta.dto.EtiquetaDTO();
            etiqueta.setDescricao("Conjunto de exemplo com descrição longa " + i);
            etiqueta.setCodigoBarras("789000000000" + i);
            etiqueta.setSku("EX-00" + i);
            etiqueta.setTamanho("GG");
            etiquetas.add(etiqueta);
        }
        Map<String, Object> params = new HashMap<>();
        params.put("LOGO", getClass().getResourceAsStream("/images/logo_etiqueta.png"));
        params.put("RODAPE", getClass().getResourceAsStream("/images/rodape_etiqueta.png"));
        params.put("INSTAGRAM", getClass().getResourceAsStream("/images/instagram_etiqueta.png"));
        JasperPrint print = JasperFillManager.fillReport(getClass().getResourceAsStream("/reports/etiqueta/relEtiquetaProdutoRoupa1Beijo.jasper"),
                params, new net.sf.jasperreports.engine.data.JRBeanCollectionDataSource(etiquetas));
        assertThat(textos(print)).contains("GG", "EX-001");
        String dir = System.getenv("IMPRESSOS_AMOSTRAS");
        if (dir == null) return;
        Files.createDirectories(Path.of(dir));
        ImageIO.write((BufferedImage) JasperPrintManager.printPageToImage(print, 0, 4f), "png", new File(dir, "etiqueta-lingerie.png"));
    }
}
