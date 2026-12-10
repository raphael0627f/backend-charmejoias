package com.manager.app.pedido.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

// vários produtos cadastrados a que um mesmo item avulso é vinculado de uma vez (tudo ou nada)
@Getter
@Setter
@NoArgsConstructor
public class PedidoItemProdutosLoteRequestDTO {

    @NotEmpty(message = "Informe ao menos um produto.")
    @Size(max = 200, message = "Informe no máximo 200 produtos por vez.")
    @Valid
    private List<PedidoItemProdutoRequestDTO> itens;
}
