package com.manager.app.configuracao;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.Map;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

// catálogo FECHADO do que o build contém: a tela só escolhe entre estes modelos de etiqueta e estes relatórios de impresso
// (nunca um caminho livre). Novo modelo ou layout exige desenvolvimento do .jasper e entrada aqui.
public final class ModelosCatalogo {

    private ModelosCatalogo() {
    }

    /** Modelo de etiqueta do build. imagens = parâmetros de imagem que o .jasper aceita (logo, rodape, instagram) e seus arquivos padrão. */
    public record Etiqueta(String id, String rotuloPadrao, String relatorio, boolean usaTamanho, String logo, String rodape, String instagram) {
        public boolean aceita(String parametro) {
            return switch (parametro) {
                case "logo" -> logo != null;
                case "rodape" -> rodape != null;
                case "instagram" -> instagram != null;
                default -> false;
            };
        }

        public String padrao(String parametro) {
            return switch (parametro) {
                case "logo" -> logo;
                case "rodape" -> rodape;
                case "instagram" -> instagram;
                default -> null;
            };
        }
    }

    public static final List<Etiqueta> ETIQUETAS = List.of(
            new Etiqueta("ANEL", "Anel", "relEtiquetaProdutoAnelCharmeJoias.jasper", false, null, null, null),
            new Etiqueta("BRINCO", "Brinco", "relEtiquetaProdutoBrincoCharmeJoias.jasper", false, null, null, null),
            new Etiqueta("ROUPA1", "Lingerie (35x60 mm)", "relEtiquetaProdutoRoupa1Beijo.jasper", true, "logo_etiqueta.png", "rodape_etiqueta.png", "instagram_etiqueta.png"),
            new Etiqueta("PIMACO", "Pimaco 96 (31x17 mm)", "relEtiquetaProdutoPimacoBeijo.jasper", false, null, null, null),
            new Etiqueta("COSMETICO1", "Geral (34x23 mm)", "relEtiquetaProdutoCosmetico1Beijo.jasper", false, "logo_etiqueta.png", null, null),
            new Etiqueta("COSMETICO2", "Geral 2 (33x30 mm)", "relEtiquetaProdutoCosmetico2Beijo.jasper", false, "logo_etiqueta.png", null, null));

    public static final List<String> TIPOS_IMPRESSO = List.of("PADRAO", "JOIAS");
    public static final List<String> IMAGENS_IMPRESSO = List.of("cabecalho", "rodape");

    public static Optional<Etiqueta> etiqueta(String id) {
        return id == null ? Optional.empty() : ETIQUETAS.stream().filter(e -> e.id().equalsIgnoreCase(id.trim())).findFirst();
    }

    private static volatile Set<String> layouts;

    /** Relatórios de consignação existentes no build (.jasper de /reports/consignacao/), por nome de arquivo. */
    public static Set<String> layoutsImpresso() {
        Set<String> l = layouts;
        if (l == null) {
            Set<String> achados = new TreeSet<>();
            try {
                for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath*:/reports/consignacao/*.jasper")) {
                    if (r.getFilename() != null) achados.add(r.getFilename());
                }
            } catch (java.io.IOException e) {
                // sem catálogo legível: nada além do que o arquivo já define
            }
            layouts = l = Set.copyOf(achados);
        }
        return new TreeSet<>(l);
    }

    private static final Map<String, String> ROTULOS_LAYOUT = Map.of(
            "relConsigJoiasCharme.jasper", "Consignação – modelo Charme Jóias",
            "relConsigJoiasNovoCharme.jasper", "Consignação – modelo Charme Jóias (novo)",
            "relConsigJoiasBeijo.jasper", "Consignação – modelo Beijo Semi-Joias",
            "relConsigJoiasNovoBeijo.jasper", "Consignação – modelo Beijo Semi-Joias (novo)",
            "relConsigSemiJoias.jasper", "Consignação – modelo Semijoias",
            "relConsigNovoSemiJoias.jasper", "Consignação – modelo Semijoias (novo)",
            "relConsigSexShop.jasper", "Consignação – modelo Sex Shop",
            "relConsigNovoSexShop.jasper", "Consignação – modelo Sex Shop (novo)");

    /** Nome do layout para a tela; sem rótulo cadastrado, o próprio nome do arquivo. */
    public static String rotuloLayout(String arquivo) {
        return ROTULOS_LAYOUT.getOrDefault(arquivo, arquivo);
    }

    public static boolean tipoImpressoValido(String tipo) {
        return tipo != null && TIPOS_IMPRESSO.contains(tipo.trim().toUpperCase());
    }

    public static boolean imagemImpressoValida(String parametro) {
        return parametro != null && IMAGENS_IMPRESSO.contains(parametro);
    }

    public static String[] nomesEtiqueta() {
        return ETIQUETAS.stream().map(Etiqueta::id).toArray(String[]::new);
    }

    static String lista() {
        return String.join(", ", Arrays.asList(nomesEtiqueta()));
    }
}
