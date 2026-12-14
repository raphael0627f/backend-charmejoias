package com.manager.app.montagem.dto;

import java.util.List;
import java.util.UUID;

// corrigir produtos da montagem: acerta as consignações ao que os pedidos alteraram depois da inclusão (retira as sobras e soma os pendentes)
public final class MontagemCorrecaoDTOs {

    private MontagemCorrecaoDTOs() {}

    public record Adicionado(Long consignacaoId, UUID produtoId, String produtoNome, Long produtoVariacaoId, int quantidade) {
    }

    public record Previa(boolean podeCorrigir, List<String> bloqueios, List<MontagemDesvinculoDTOs.Retirado> retirar, List<Adicionado> adicionar,
                         int totalUnidadesRetirar, int totalUnidadesAdicionar, List<Long> pedidosIds) {
    }

    public record Resultado(MontagemConferenciaDTO conferencia, List<MontagemDesvinculoDTOs.Retirado> retirados, List<Adicionado> adicionados) {
    }
}
