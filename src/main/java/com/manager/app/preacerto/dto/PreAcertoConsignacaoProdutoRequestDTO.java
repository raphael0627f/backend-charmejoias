package com.manager.app.preacerto.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
public class PreAcertoConsignacaoProdutoRequestDTO {

    private UUID produtoId;
    private Long produtoVariacaoId;
    private UUID joiaId;
    // item extra (só com app.regras.permitir-produtos-extras); false = item normal
    private boolean extra;

    @NotNull(message = "O campo Quantidade é obrigatório.")
    private Integer quantidade;

    private BigDecimal preco;
}
