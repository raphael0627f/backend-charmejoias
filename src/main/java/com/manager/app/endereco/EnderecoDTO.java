package com.manager.app.endereco;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
public class EnderecoDTO {

    private Long id;
    @NotBlank(message = "O campo Logradouro é obrigatório.")
    private String logradouro;

    private String numero;
    private String complemento;

    @NotBlank(message = "O campo Logradouro é obrigatório.")
    private String bairro;

    @NotBlank(message = "O campo Município é obrigatório.")
    private String municipio;

    @NotBlank(message = "O campo UF é obrigatório.")
    private String uf;

    @NotBlank(message = "O campo CEP é obrigatório.")
    private String cep;

    private String ibge;
    private boolean principal;

    private String pontoReferencia;
    private String descricao;

    // opcional; só é gravado para endereços de clientes (nos demais cadastros é ignorado)
    @Size(max = 20, message = "O telefone do endereço deve ter no máximo 20 caracteres.")
    private String telefone;
    private BigDecimal latitude;
    private BigDecimal longitude;
}
