package com.manager.app.financeiro.dto;

import java.math.BigDecimal;
import java.util.List;

// situação financeira do pré-acerto de várias consignações (Planejador de Rotas)
public final class SituacaoFinanceiraConsignacaoDTOs {

    private SituacaoFinanceiraConsignacaoDTOs() {}

    public record Request(List<Long> consignacaoIds) {
    }

    // saldoEmAberto e valorAbatido consideram somente os títulos ativos do pré-acerto (zero sem título)
    public record Item(Long consignacaoId, Long preAcertoId, BigDecimal valorPreAcerto, boolean possuiTitulo, BigDecimal valorAbatido,
                       BigDecimal saldoEmAberto) {
    }
}
