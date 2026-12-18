package com.manager.app.relatorio;

import com.manager.app.shared.RelatorioTexto;
import net.sf.jasperreports.engine.JRField;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.util.JRLoader;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

// campo ausente do cliente/pedido não pode virar o texto "null" nos impressos; com tudo preenchido o texto é o mesmo de sempre
class ImpressosSemNullTest {

    private static final String[] CONSIGNACOES_COM_CLIENTE = {"consignacao/relConsigJoiasCharme", "consignacao/relConsigSemiJoias", "consignacao/relConsigSexShop"};
    private static final String[] CONSIGNACOES_SEM_CLIENTE = {"consignacao/relConsigJoiasNovoCharme", "consignacao/relConsigNovoSemiJoias", "consignacao/relConsigNovoSexShop", "consignacao/relConsigJoiasNovoBeijo"};

    private JasperPrint preencher(String relatorio, Set<String> ausentes) throws Exception {
        JasperReport rel;
        try (InputStream in = getClass().getResourceAsStream("/reports/" + relatorio + ".jasper")) {
            rel = (JasperReport) JRLoader.loadObject(in);
        }
        Map<String, Object> linha = new HashMap<>();
        for (JRField f : rel.getFields()) {
            if (ausentes.contains(f.getName())) continue;
            Class<?> c = f.getValueClass();
            Object v = null;
            if (c == String.class) v = "V" + f.getName();
            else if (c == Integer.class) v = 3;
            else if (c == Long.class) v = 3L;
            else if (c == Double.class) v = 12.5;
            else if (c == BigDecimal.class) v = new BigDecimal("12.50");
            else if (c == java.sql.Date.class) v = java.sql.Date.valueOf("2026-05-04");
            else if (c == Boolean.class) v = Boolean.TRUE;
            linha.put(f.getName(), v);
        }
        Map<String, String> fixos = Map.of("dataEntrega", "04/05/2026", "dataAcerto", "20/05/2026", "dataCriacao", "171226", "celular", "21999990000",
                "telefone", "2133334444", "cep", "20000000", "logradouro", "RUA TESTE", "bairro", "BAIRRO TESTE", "municipio", "CIDADE TESTE");
        fixos.forEach((k, v) -> {
            if (linha.get(k) instanceof String && !ausentes.contains(k)) linha.put(k, v);
        });
        byte[] imagem = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
        Map<String, Object> params = new HashMap<>();
        for (JRParameter p : rel.getParameters()) {
            if (p.isSystemDefined()) continue;
            if (p.getValueClass() == InputStream.class) params.put(p.getName(), new ByteArrayInputStream(imagem));
            else if (p.getName().equals("MOSTRA_DATA_CRIACAO")) params.put(p.getName(), Boolean.TRUE);
        }
        return JasperFillManager.fillReport(rel, params, new JRMapCollectionDataSource(List.of((Map<String, ?>) linha)));
    }

    private static List<String> textos(JasperPrint print) {
        java.util.ArrayList<String> lista = new java.util.ArrayList<>();
        for (var pagina : print.getPages()) {
            for (var e : pagina.getElements()) {
                if (e instanceof JRPrintText t && t.getFullText() != null) lista.add(t.getFullText());
            }
        }
        return lista;
    }

    private List<String> textos(String relatorio, String... ausentes) throws Exception {
        return textos(preencher(relatorio, new HashSet<>(Arrays.asList(ausentes))));
    }

    private void amostra(String nome, String relatorio, String... ausentes) throws Exception {
        String dir = System.getenv("IMPRESSOS_AMOSTRAS");
        if (dir == null || dir.isBlank()) return;
        Files.createDirectories(Path.of(dir));
        Files.write(Path.of(dir, nome + ".pdf"), JasperExportManager.exportReportToPdf(preencher(relatorio, new HashSet<>(Arrays.asList(ausentes)))));
    }

    private static void semNull(List<String> textos, String relatorio) {
        assertThat(textos).as(relatorio).noneMatch(t -> t.toLowerCase().contains("null"));
    }

    @Test
    void consignacoesComClienteCompletoSaemComOsMesmosTextosDeSempre() throws Exception {
        for (String r : CONSIGNACOES_COM_CLIENTE) {
            List<String> t = textos(r);
            assertThat(t).as(r).contains("RUA TESTE - VnuCasa - BAIRRO TESTE - CIDADE TESTE - Vuf - 20000000",
                    "21999990000 / 2133334444  Vcomplemento", "VnomeCliente   Cód.: VcodCliente");
            if (r.endsWith("relConsigSexShop")) assertThat(t).contains("Vcpf_cnpj", "Vdocumento");
            semNull(t, r);
            amostra("consignacao-" + r.substring(r.indexOf('/') + 1) + "-cliente-completo", r);
        }
    }

    @Test
    void consignacoesComClienteSemTelefoneComplementoBairroNumeroECodigoNaoImprimemNull() throws Exception {
        for (String r : CONSIGNACOES_COM_CLIENTE) {
            List<String> t = textos(r, "telefone", "complemento", "bairro", "nuCasa", "codCliente", "tipoProduto", "cpf_cnpj", "documento");
            assertThat(t).as(r).contains("RUA TESTE - CIDADE TESTE - Vuf - 20000000", "21999990000", "VnomeCliente");
            semNull(t, r);
            amostra("consignacao-" + r.substring(r.indexOf('/') + 1) + "-cliente-campos-ausentes", r, "telefone", "complemento", "bairro", "nuCasa", "codCliente", "tipoProduto", "cpf_cnpj", "documento");
        }
    }

    @Test
    void clienteSemEnderecoNemTelefonesNaoImprimeNull() throws Exception {
        for (String r : CONSIGNACOES_COM_CLIENTE) {
            List<String> t = textos(r, "logradouro", "nuCasa", "bairro", "municipio", "uf", "cep", "complemento", "celular", "telefone", "cpf_cnpj", "documento");
            semNull(t, r);
        }
    }

    @Test
    void consignacoesSemClienteNaoImprimemNullSemCategoriaDoProduto() throws Exception {
        for (String r : CONSIGNACOES_SEM_CLIENTE) {
            semNull(textos(r), r);
            semNull(textos(r, "tipoProduto", "dataCriacao"), r);
        }
    }

    @Test
    void montagemEPedidosSemCamposOpcionaisNaoImprimemNull() throws Exception {
        List<String> completo = textos("montagem/relMontagemKit");
        assertThat(completo).anyMatch(t -> t.contains("Data do acerto: 20/05/2026"));
        List<String> sem = textos("montagem/relMontagemKit", "dataAcerto");
        semNull(sem, "relMontagemKit");
        assertThat(sem).noneMatch(t -> t.contains("Data do acerto"));

        assertThat(textos("pedido/relPedidoIndividual")).anyMatch(t -> t.contains("Entrega: 04/05/2026"));
        semNull(textos("pedido/relPedidoIndividual", "dataEntrega"), "relPedidoIndividual");

        for (String r : new String[]{"pedido/relPedidoFinal", "pedido/relPedidoGrupo"}) {
            assertThat(textos(r)).as(r).contains(" VmunicipioCliente", " VnomeCliente");
            semNull(textos(r, "municipioCliente", "nomeCliente"), r);
        }
    }

    @Test
    void auxiliarJuntaSoOQueEstaPreenchido() {
        assertThat(RelatorioTexto.juntar(" - ", "a", null, " ", "b")).isEqualTo("a - b");
        assertThat(RelatorioTexto.juntar(" - ", "a", "b", "c")).isEqualTo("a - b - c");
        assertThat(RelatorioTexto.juntar(" - ")).isEmpty();
        assertThat(RelatorioTexto.vazio(null)).isEmpty();
        assertThat(RelatorioTexto.vazio(7)).isEqualTo("7");
    }

    // Acerto Joias: a página de cada consignação lê as chaves do ConsignacaoService (antes os campos tinham nomes do sistema legado e saíam vazios/"null")
    @Test
    void paginaDeConsignacaoDoAcertoJoiaUsaOsDadosEnaoImprimeNull() throws Exception {
        String r = "acertojoia/relAcerto";
        List<String> t = textos(r);
        assertThat(t).contains("VnomeCliente   Cód.: VcodCliente", "RUA TESTE - VnuCasa - BAIRRO TESTE - CIDADE TESTE - Vuf - 20000000",
                "21999990000 / 2133334444  Vcomplemento", "Vcpf_cnpj", "Vdocumento");
        assertThat(t).anyMatch(x -> x.contains("Total Peças: 3") && x.contains("04/05/2026") && x.contains("KIT: Vkit"));
        semNull(t, r);
        List<String> sem = textos(r, "telefone", "complemento", "bairro", "nuCasa", "codCliente", "cpf_cnpj", "documento", "kit", "dataEntrega", "tipoProduto");
        semNull(sem, r);
        assertThat(sem).contains("VnomeCliente", "21999990000");
        amostra("acerto-joia-pagina-consignacao-completa", r);
        amostra("acerto-joia-pagina-consignacao-campos-ausentes", r, "telefone", "complemento", "bairro", "nuCasa", "codCliente", "cpf_cnpj", "documento", "kit", "dataEntrega", "tipoProduto");
    }
}
