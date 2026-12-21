package com.manager.app.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class TrocarSenhaRequestDTO {
    @NotBlank(message = "O campo Senha atual é obrigatório.")
    private String senhaAtual;
    @NotBlank(message = "O campo Nova senha é obrigatório.")
    private String novaSenha;
}
