package com.manager.app.pedido.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// pedido em REVISAO: nova quantidade DISPONÍVEL do item (quantidade - cancelada). Reduzir exige motivo (vira cancelamento parcial)
@Getter
@Setter
@NoArgsConstructor
public class PedidoItemQuantidadeRequestDTO {

    @NotNull(message = "O campo Quantidade é obrigatório.")
    @Positive(message = "A quantidade deve ser maior que zero. Para retirar o item por completo, cancele o item.")
    private Integer quantidade;

    private String motivo;
}
