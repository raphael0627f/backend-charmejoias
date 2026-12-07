package com.manager.app.produto.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

// colar lista de códigos no pedido: resolve SKU / código de barras / referência em lote
public final class ResolverCodigosDTOs {

    private ResolverCodigosDTOs() {}

    public record Request(@NotEmpty(message = "Informe ao menos um código.") List<String> codigos) {
    }

    // produto = o primeiro que bateu; produtos = todos (código ambíguo); produtoVariacaoId = variação cujo SKU/código de barras bateu (quando for o caso)
    public record Resultado(String codigo, boolean encontrado, ProdutoResponseDTO produto, Long produtoVariacaoId, List<ProdutoResponseDTO> produtos) {
    }

    public record Resposta(List<Resultado> resultados, int total, int encontrados, int naoEncontrados) {
    }
}
