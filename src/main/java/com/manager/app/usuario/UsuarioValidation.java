package com.manager.app.usuario;

import com.manager.app.shared.exception.ObjetoExistenteException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class UsuarioValidation {

    // mesma mensagem para qualquer login em uso, sem repetir o login: não distingue contas ocultas
    static final String LOGIN_INDISPONIVEL = "Login indisponível. Informe outro nome de usuário.";

    private final UsuarioRepository repository;

    public void usuarioExistenteCreate(String usuario){
        if (repository.existsByUsuario(usuario)) {
            throw new ObjetoExistenteException(LOGIN_INDISPONIVEL);
        }
    }

    public void usuarioExistenteUpdate(String usuario, UUID id){
        if (repository.existsByUsuarioAndIdNot(usuario, id)) {
            throw new ObjetoExistenteException(LOGIN_INDISPONIVEL);
        }
    }
}
