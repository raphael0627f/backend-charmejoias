package com.manager.app.security;

import org.springframework.security.access.AccessDeniedException;

// 403 com mensagem própria para o usuário (já formal e sem nomes internos); o detalhe técnico (permissão exigida) vai só ao log
public class AcessoNegadoException extends AccessDeniedException {

    private final String detalheTecnico;

    public AcessoNegadoException(String mensagemUsuario, String detalheTecnico) {
        super(mensagemUsuario);
        this.detalheTecnico = detalheTecnico;
    }

    public String getDetalheTecnico() {
        return detalheTecnico;
    }
}
