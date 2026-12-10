package com.manager.app.financeiro.dto;

import java.math.BigDecimal;
import java.util.List;

// situação financeira do pré-acerto de várias consignações (Planejador de Rotas)
public final class SituacaoFinanceiraConsignacaoDTOs {

    private SituacaoFinanceiraConsignacaoDTOs() {}

    public record Request(List<Long> consignacaoIds) {
    }

    // possuiTitulo, valorAbatido e saldoEmAberto consideram os títulos ativos do pré-acerto e, com acerto confirmado, também os do acerto.
    // valorEmAberto é o número pronto para a tela (com acerto confirmado, vale o acerto)
    public record Item(Long consignacaoId, Long preAcertoId, BigDecimal valorPreAcerto, boolean possuiTitulo, BigDecimal valorAbatido,
                       BigDecimal saldoEmAberto, boolean acertoConfirmado, Long acertoId, BigDecimal valorAcerto, BigDecimal valorEmAberto,
                       // soma dos excedentes A_DESTINAR (não cancelados) do pré-acerto e do acerto da consignação
                       BigDecimal valorExcedenteADestinar) {
    }
}
