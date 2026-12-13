package com.manager.app.montagem.dto;

import java.util.List;
import java.util.UUID;

// desvincular um pedido da montagem: prévia (sem efeito) e resultado. Os produtos que o pedido incluiu na consignação são retirados dela
public final class MontagemDesvinculoDTOs {

    private MontagemDesvinculoDTOs() {}

    // produto/variação retirado (ou a retirar) de uma consignação, somando os itens do pedido
    public record Retirado(Long consignacaoId, UUID produtoId, String produtoNome, Long produtoVariacaoId, int quantidade) {
    }

    // quantidade registrada que NÃO é retirada automaticamente (registro anterior à identificação do produto): o usuário ajusta a consignação manualmente
    public record NaoRetirado(Long pedidoProdutoId, Long consignacaoId, String descricao, int quantidade, String motivo) {
    }

    // podeDesvincular = false quando há bloqueios (mensagens formais); totais só consideram os retirados
    public record Previa(Long pedidoId, boolean podeDesvincular, List<String> bloqueios, List<Retirado> retirados, List<NaoRetirado> naoRetirados,
                         int totalUnidades, int totalProdutos, List<Long> consignacaoIds) {
    }

    public record Resultado(MontagemResponseDTO montagem, List<Retirado> retirados, List<NaoRetirado> naoRetirados) {
    }
}
