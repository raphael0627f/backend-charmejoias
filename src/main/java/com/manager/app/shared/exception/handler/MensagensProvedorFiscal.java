package com.manager.app.shared.exception.handler;

import com.manager.app.notafiscal.client.ContoraApiException;
import org.springframework.http.HttpStatus;

import java.util.regex.Pattern;

// textos formais para as falhas do provedor fiscal (Contora); o texto técnico original nunca vai ao usuário
public final class MensagensProvedorFiscal {

    private MensagensProvedorFiscal() {}

    static final String ARQUIVO = "Não foi possível obter o arquivo da nota fiscal no provedor fiscal. Verifique a configuração da integração ou tente novamente.";
    static final String ACESSO = "Não foi possível acessar o provedor fiscal. Verifique a configuração da integração ou tente novamente.";
    static final String NAO_ENCONTRADO = "O arquivo ou documento solicitado não foi encontrado no provedor fiscal.";
    static final String RECUSADO = "O provedor fiscal recusou a solicitação. Verifique os dados da nota fiscal e tente novamente.";
    static final String INDISPONIVEL = "O provedor fiscal está indisponível no momento. Tente novamente em instantes.";
    static final String GENERICA = "Não foi possível concluir a operação com o provedor fiscal. Tente novamente ou contate o administrador do sistema.";

    private static final Pattern SEGREDO = Pattern.compile("(?i)(bearer\s+)[A-Za-z0-9._~+/=-]{8,}|(api[_-]?key|token|secret|password|senha)(\"?\s*[:=]\s*\"?)[^\s\",}]{4,}");

    public static HttpStatus statusDe(ContoraApiException e) {
        return e.isIndisponivel() ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY;
    }

    public static String mensagemDe(ContoraApiException e, String rota) {
        boolean rotaDeArquivo = rota != null && (rota.contains("/xml") || rota.contains("/danfe") || rota.contains("/pdf"));
        if (e.isIndisponivel()) return INDISPONIVEL;
        Integer s = e.getStatusProvedor();
        if (s == null) return GENERICA;
        if (s == 401 || s == 403) return rotaDeArquivo ? ARQUIVO : ACESSO;
        if (s == 404) return rotaDeArquivo ? ARQUIVO : NAO_ENCONTRADO;
        return rotaDeArquivo ? ARQUIVO : RECUSADO;
    }

    // remove credenciais do texto técnico antes de gravar no log e limita o tamanho
    public static String semSegredos(String texto) {
        if (texto == null) return null;
        String limpo = SEGREDO.matcher(texto).replaceAll(m -> m.group(1) != null ? m.group(1) + "***" : m.group(2) + m.group(3) + "***");
        return limpo.length() > 400 ? limpo.substring(0, 400) + "..." : limpo;
    }
}
