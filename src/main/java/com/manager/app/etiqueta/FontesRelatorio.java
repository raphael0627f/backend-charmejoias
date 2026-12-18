package com.manager.app.etiqueta;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.fonts.FontFamily;
import net.sf.jasperreports.engine.fonts.SimpleFontExtensionHelper;
import net.sf.jasperreports.extensions.ExtensionsEnvironment;
import net.sf.jasperreports.extensions.ExtensionsRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// Registra no JasperReports a família "Comic Sans MS" a partir de uma PASTA DO SERVIDOR (app.storage.fontes-path), em vez de
// distribuí-la no repositório (fonte proprietária). A pasta deve ter ComicSansMS.ttf, ComicSansMS-Bold.ttf, ComicSansMS-Italic.ttf
// e ComicSansMS-BoldItalic.ttf. Sem a pasta/arquivos o sistema sobe normalmente: só o relatório que usa a fonte (Roupa1Beijo) não gera.
@Slf4j
@Component
public class FontesRelatorio {

    static final String FAMILIA = "Comic Sans MS";
    static final String[] ARQUIVOS = {"ComicSansMS.ttf", "ComicSansMS-Bold.ttf", "ComicSansMS-Italic.ttf", "ComicSansMS-BoldItalic.ttf"};

    private final String pasta;

    public FontesRelatorio(@Value("${app.storage.fontes-path:../fontes}") String pasta) {
        this.pasta = pasta;
    }

    @PostConstruct
    void iniciar() {
        registrar(Path.of(pasta));
    }

    // devolve true se a família foi registrada
    public static boolean registrar(Path pastaFontes) {
        try {
            for (String arquivo : ARQUIVOS) {
                if (!Files.isRegularFile(pastaFontes.resolve(arquivo))) {
                    log.warn("Fonte {} não encontrada em {}: o relatório de etiqueta que a usa não poderá ser gerado.", arquivo, pastaFontes.toAbsolutePath().normalize());
                    return false;
                }
            }
            String xml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <fontFamilies>
                      <fontFamily name="%s">
                        <normal><![CDATA[%s]]></normal>
                        <bold><![CDATA[%s]]></bold>
                        <italic><![CDATA[%s]]></italic>
                        <boldItalic><![CDATA[%s]]></boldItalic>
                        <pdfEncoding>Identity-H</pdfEncoding>
                        <pdfEmbedded>true</pdfEmbedded>
                      </fontFamily>
                    </fontFamilies>
                    """.formatted(FAMILIA, url(pastaFontes, ARQUIVOS[0]), url(pastaFontes, ARQUIVOS[1]), url(pastaFontes, ARQUIVOS[2]), url(pastaFontes, ARQUIVOS[3]));
            try (InputStream entrada = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))) {
                incluir(SimpleFontExtensionHelper.getInstance().loadFontFamilies(DefaultJasperReportsContext.getInstance(), entrada));
            }
            return true;
        } catch (IOException | RuntimeException e) {
            log.warn("Não foi possível registrar as fontes do relatório de etiqueta: {}", e.getMessage());
            return false;
        }
    }

    private static final List<FontFamily> FAMILIAS = new CopyOnWriteArrayList<>();
    private static boolean instalado;

    // soma as famílias às do JasperReports (extensões do classpath continuam valendo); registrar de novo substitui a família de mesmo nome
    private static synchronized void incluir(List<FontFamily> novas) {
        for (FontFamily nova : novas) {
            FAMILIAS.removeIf(f -> f.getName().equals(nova.getName()));
            FAMILIAS.add(nova);
        }
        if (instalado) return;
        ExtensionsRegistry original = ExtensionsEnvironment.getExtensionsRegistry();
        ExtensionsEnvironment.setSystemExtensionsRegistry(new ExtensionsRegistry() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> List<T> getExtensions(Class<T> tipo) {
                List<T> lista = new ArrayList<>(original.getExtensions(tipo));
                if (FontFamily.class.equals(tipo)) lista.addAll((List<T>) FAMILIAS);
                return lista;
            }
        });
        instalado = true;
    }

    private static String url(Path pasta, String arquivo) {
        return pasta.resolve(arquivo).toAbsolutePath().normalize().toUri().toString();
    }
}
