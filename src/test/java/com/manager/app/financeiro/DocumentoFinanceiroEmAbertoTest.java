package com.manager.app.financeiro;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

// coluna "Em aberto" dos títulos do documento/consignação: saldo + previstos restantes
class DocumentoFinanceiroEmAbertoTest {

    private static BigDecimal v(String s) {
        return new BigDecimal(s);
    }

    private static ContaReceber titulo(String recebido, SituacaoContaReceber situacao) {
        ContaReceber c = new ContaReceber();
        c.setValor(v("100"));
        c.setValorRecebido(v(recebido));
        c.setSituacao(situacao);
        c.definirEncargosPrevistos(EncargosPrevistos.de(v("10"), v("5"), v("2")));
        return c;
    }

    private static TotaisRecebimento pago(String juros, String multa, String desconto) {
        return new TotaisRecebimento(1L, BigDecimal.ZERO, BigDecimal.ZERO, v(juros), v(multa), v(desconto), BigDecimal.ZERO, BigDecimal.ZERO);
    }

    @Test
    void somaOSaldoAosPrevistosRestantesEZeraQuitadoECancelado() {
        assertThat(DocumentoFinanceiroService.emAberto(titulo("0", SituacaoContaReceber.ABERTO), TotaisRecebimento.ZERO)).isEqualByComparingTo("113");
        assertThat(DocumentoFinanceiroService.emAberto(titulo("40", SituacaoContaReceber.RECEBIDO_PARCIAL), pago("4", "5", "0"))).isEqualByComparingTo("64");
        assertThat(DocumentoFinanceiroService.emAberto(titulo("100", SituacaoContaReceber.RECEBIDO), TotaisRecebimento.ZERO)).isEqualByComparingTo("0");
        assertThat(DocumentoFinanceiroService.emAberto(titulo("0", SituacaoContaReceber.CANCELADO), TotaisRecebimento.ZERO)).isEqualByComparingTo("0");
    }
}
