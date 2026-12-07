package com.manager.app.shared;

import com.manager.app.notafiscal.client.ContoraApiException;
import com.manager.app.security.MensagensAcesso;
import com.manager.app.shared.exception.handler.MensagensProvedorFiscal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;

class MensagensFormaisQa68Test {

    private static ContoraApiException erro(Integer status, boolean indisponivel) {
        return new ContoraApiException("Erro na API da Contora: " + status + " - Bearer token ausente", status, indisponivel);
    }

    @Test
    void credencialDoProvedorViraMensagemFormalSem502Tecnico() {
        String m = MensagensProvedorFiscal.mensagemDe(erro(401, false), "uri=/notas-fiscais/5/xml");
        assertTrue(m.startsWith("Não foi possível obter o arquivo da nota fiscal no provedor fiscal."));
        assertFalse(m.toLowerCase().contains("bearer"));
        assertEquals(HttpStatus.BAD_GATEWAY, MensagensProvedorFiscal.statusDe(erro(401, false)));
        assertTrue(MensagensProvedorFiscal.mensagemDe(erro(403, false), "uri=/notas-fiscais/5/emitir").startsWith("Não foi possível acessar o provedor fiscal."));
    }

    @Test
    void indisponibilidadeEhTresZeroTres() {
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, MensagensProvedorFiscal.statusDe(erro(500, false)));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, MensagensProvedorFiscal.statusDe(new ContoraApiException("sem resposta", null, true)));
        assertTrue(MensagensProvedorFiscal.mensagemDe(erro(503, false), "uri=/notas-fiscais/5/danfe").startsWith("O provedor fiscal está indisponível"));
    }

    @Test
    void outrosCasosTemTextoFormal() {
        assertTrue(MensagensProvedorFiscal.mensagemDe(erro(404, false), "uri=/notas-fiscais/5/status").startsWith("O arquivo ou documento solicitado não foi encontrado"));
        assertTrue(MensagensProvedorFiscal.mensagemDe(erro(422, false), "uri=/notas-fiscais/5/emitir").startsWith("O provedor fiscal recusou a solicitação"));
        assertTrue(MensagensProvedorFiscal.mensagemDe(new ContoraApiException("Falha ao ler o arquivo do certificado."), "uri=/empresas").startsWith("Não foi possível concluir a operação"));
    }

    @Test
    void logNaoCarregaTokenNemSegredos() {
        String limpo = MensagensProvedorFiscal.semSegredos("Authorization: Bearer abcdef1234567890XYZ falhou; api_key=SEGREDO123456 e \"token\":\"ZZZZ9999\"");
        assertFalse(limpo.contains("abcdef1234567890XYZ"));
        assertFalse(limpo.contains("SEGREDO123456"));
        assertFalse(limpo.contains("ZZZZ9999"));
    }

    @Test
    void mensagemPadraoDo403EFormalESemNomeInternoDePermissao() {
        assertEquals("Você não possui permissão para executar esta ação. Solicite ao administrador do sistema a liberação.", MensagensAcesso.PADRAO);
        assertFalse(MensagensAcesso.PADRAO.contains("_"));
    }

    @Test
    void mensagemEspecificaUsaLinguagemDeTelaENuncaONomeDaPermissao() {
        String m = MensagensAcesso.exigindo("devolver o excedente ao cliente", "CONTA_PAGAR_GERENCIAR");
        assertEquals("Para devolver o excedente ao cliente é necessária a permissão de gerenciar contas a pagar. Solicite ao administrador do sistema a liberação.", m);
        assertFalse(m.contains("CONTA_PAGAR"));
        String e = MensagensAcesso.daExpressao("hasAuthority('CREDITO_CLIENTE_GERENCIAR')");
        assertTrue(e.contains("gerenciar o crédito do cliente"));
        assertFalse(e.contains("CREDITO_CLIENTE"));
        assertTrue(MensagensAcesso.daExpressao("hasAnyAuthority('CREDITO_CLIENTE_VISUALIZAR', 'CREDITO_CLIENTE_GERENCIAR')").contains(" ou de "));
        assertEquals(MensagensAcesso.PADRAO, MensagensAcesso.daExpressao("hasAuthority('PERMISSAO_DESCONHECIDA')"));
        assertEquals(MensagensAcesso.PADRAO, MensagensAcesso.exigindo("fazer algo", "NAO_EXISTE"));
    }
}
