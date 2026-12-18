package com.manager.app.produto.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

// colar lista de códigos no pedido: resolve SKU / código de barras / referência em lote
public final class ResolverCodigosDTOs {

    private ResolverCodigosDTOs() {}

    public record Request(@NotEmpty(message = "Informe ao menos um código.") List<String> codigos, com.manager.app.produto.ClasseProduto classe) {
    }

    // produto = o primeiro que bateu; produtos = todos (código ambíguo); produtoVariacaoId = variação cujo SKU/código de barras bateu (quando for o caso)
    // status: ENCONTRADO (adicionável) | NAO_ENCONTRADO | INATIVO (existe, mas produto/variação está inativo: traz produtoInativo e NÃO é adicionável).
    // encontrado continua true só para ENCONTRADO (compatibilidade)
    public record Resultado(String codigo, boolean encontrado, ProdutoResponseDTO produto, Long produtoVariacaoId, List<ProdutoResponseDTO> produtos,
                            String status, ProdutoInativo produtoInativo) {
    }

    public record ProdutoInativo(java.util.UUID id, String nome, String sku, String codigoBarras, String referencia) {
    }

    // naoEncontrados e encontrados não contam os INATIVOS (inativos é o total deles)
    public record Resposta(List<Resultado> resultados, int total, int encontrados, int naoEncontrados, int inativos) {
    }
}
