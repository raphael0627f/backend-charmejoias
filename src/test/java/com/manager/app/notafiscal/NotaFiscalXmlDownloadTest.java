package com.manager.app.notafiscal;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;

// XML da nota sempre como anexo (baixa em vez de abrir no navegador)
class NotaFiscalXmlDownloadTest {

    @Test
    void xmlSaiComoAnexoComNomeEntreAspas() {
        ResponseEntity<byte[]> r = NotaFiscalController.xmlComoAnexo("<a/>".getBytes(), "35260112345678000190550010000000011000000011.xml");
        assertEquals(MediaType.APPLICATION_XML, r.getHeaders().getContentType());
        String cd = r.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertTrue(cd.startsWith("attachment;"), cd);
        assertTrue(cd.contains("filename=\"35260112345678000190550010000000011000000011.xml\""), cd);
        assertFalse(cd.contains("inline"));
        assertEquals("nosniff", r.getHeaders().getFirst("X-Content-Type-Options"));
    }

    @Test
    void nomeEhSanitizadoSemCaminhosEComExtensaoXml() {
        assertEquals("nota.xml", NotaFiscalController.nomeSeguro("../../etc/nota.xml"));
        assertEquals("nota.xml", NotaFiscalController.nomeSeguro(".." + (char) 92 + "nota.xml"));
        assertEquals("nfe_1_2_.xml", NotaFiscalController.nomeSeguro("nfe 1\"2;.xml"));
        assertEquals("abc.xml", NotaFiscalController.nomeSeguro("abc"));
        assertEquals("nota-fiscal.xml", NotaFiscalController.nomeSeguro(null));
        assertEquals("nota-fiscal.xml", NotaFiscalController.nomeSeguro("   "));
    }
}
