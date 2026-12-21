package com.manager.app.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponseDTO {
    private String token;
    private String refreshToken;
    private long expiresInSeconds;
    private String usuario;
    private String nome;
    private String perfil;
    private List<String> permissoes;
    // true = a senha é provisória: o front deve abrir apenas a tela de troca de senha
    private boolean trocarSenha;
    // true = conta de super administrador: o front abre só o painel de configuração do sistema
    private boolean superAdmin;
}
