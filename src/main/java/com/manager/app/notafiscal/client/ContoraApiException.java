package com.manager.app.notafiscal.client;

// falha ao falar com o provedor fiscal (Contora). A mensagem é TÉCNICA (só para o log); quem responde ao usuário é o RestExceptionHandler, com texto formal
// escolhido pelo status do provedor (statusProvedor nulo = falha sem resposta HTTP ou interna da integração)
public class ContoraApiException extends RuntimeException {

    private final Integer statusProvedor;
    private final boolean indisponivel;

    public ContoraApiException(String message) {
        this(message, null, false);
    }

    public ContoraApiException(String message, Integer statusProvedor, boolean indisponivel) {
        super(message);
        this.statusProvedor = statusProvedor;
        this.indisponivel = indisponivel;
    }

    public Integer getStatusProvedor() {
        return statusProvedor;
    }

    // rede/tempo esgotado ou erro 5xx do provedor
    public boolean isIndisponivel() {
        return indisponivel || (statusProvedor != null && statusProvedor >= 500);
    }
}
