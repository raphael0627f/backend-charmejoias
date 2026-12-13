package com.manager.app.financeiro;

import com.manager.app.security.AcessoNegadoException;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// baixa com desconto total (valor total zero): inferência pelos valores, regras de saldo inteiro e motivo, sem banco/forma, estorno sem banco
class DescontoTotalTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 12, 13);

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    private static BigDecimal v(String s) {
        return new BigDecimal(s);
    }

    private static ContaReceber receber(String valor, String recebido) {
        ContaReceber c = new ContaReceber();
        c.setId(1L);
        c.setNumero(5L);
        c.setValor(v(valor));
        c.setValorRecebido(v(recebido));
        c.setSituacao(ContaReceberCalculo.situacaoPara(c.getValor(), c.getValorRecebido()));
        return c;
    }

    private static ContaPagar pagar(String valor, String pago) {
        ContaPagar c = new ContaPagar();
        c.setId(2L);
        c.setNumero(6L);
        c.setValor(v(valor));
        c.setValorPago(v(pago));
        c.setSituacao(ContaPagarCalculo.situacaoPara(c.getValor(), c.getValorPago()));
        return c;
    }

    // ---- inferência ----

    @Test
    void infereDescontoTotalSomenteQuandoODescontoCobreTudo() {
        assertThat(RecebimentoCalculo.descontoTotal(v("100"), null, null, v("100"))).isTrue();
        assertThat(RecebimentoCalculo.descontoTotal(v("100"), v("10"), v("5"), v("115"))).isTrue();
        assertThat(RecebimentoCalculo.descontoTotal(v("100"), null, null, v("99.99"))).isFalse();
        assertThat(RecebimentoCalculo.descontoTotal(v("100"), null, null, null)).isFalse();
        assertThat(RecebimentoCalculo.descontoTotal(null, null, null, v("100"))).isFalse();
        assertThat(PagamentoCalculo.descontoTotal(v("100"), null, null, v("100"))).isTrue();
        assertThat(PagamentoCalculo.descontoTotal(v("100"), null, null, v("50"))).isFalse();
    }

    // ---- receber ----

    @Test
    void receberTituloEmAbertoTotalFechaComOrigemDescontoSemBancoEForma() {
        ContaReceber t = receber("100.00", "0");
        ContaReceberRecebimento r = RecebimentoCalculo.quitarComDescontoTotal(t, HOJE, v("100.00"), null, null, v("100.00"), "  Acordo comercial  ", HOJE);
        assertThat(r.getOrigem()).isEqualTo(ContaReceberRecebimento.Origem.DESCONTO);
        assertThat(r.isDesconto()).isTrue();
        assertThat(r.getBanco()).isNull();
        assertThat(r.getFormaPagamento()).isNull();
        assertThat(r.getValorTotal()).isEqualByComparingTo("0");
        assertThat(r.getDesconto()).isEqualByComparingTo("100.00");
        assertThat(r.getObservacao()).isEqualTo("Acordo comercial");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.RECEBIDO);
        assertThat(t.getValorRecebido()).isEqualByComparingTo("100.00");
    }

    @Test
    void receberTituloComPagamentoParcialQuitaSoOSaldoRestante() {
        ContaReceber t = receber("100.00", "40.00");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.RECEBIDO_PARCIAL);
        ContaReceberRecebimento r = RecebimentoCalculo.quitarComDescontoTotal(t, HOJE, v("60.00"), null, null, v("60.00"), "Saldo perdoado", HOJE);
        assertThat(r.getValorPrincipal()).isEqualByComparingTo("60.00");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.RECEBIDO);
        assertThat(t.getValorRecebido()).isEqualByComparingTo("100.00");
    }

    @Test
    void receberRecusaPrincipalParcialObservacaoCurtaDataFuturaETituloQuitado() {
        assertThatThrownBy(() -> RecebimentoCalculo.quitarComDescontoTotal(receber("100.00", "0"), HOJE, v("50.00"), null, null, v("50.00"), "Motivo ok", HOJE))
                .isInstanceOf(ItemInvalidoException.class).hasMessage("O desconto total quita somente o saldo inteiro em aberto: informe o valor principal de R$ 100,00.");
        assertThatThrownBy(() -> RecebimentoCalculo.quitarComDescontoTotal(receber("100.00", "0"), HOJE, v("150.00"), null, null, v("150.00"), "Motivo ok", HOJE))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("saldo inteiro");
        assertThatThrownBy(() -> RecebimentoCalculo.quitarComDescontoTotal(receber("100.00", "0"), HOJE, v("100.00"), null, null, v("100.00"), "abc", HOJE))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("pelo menos 5 caracteres");
        assertThatThrownBy(() -> RecebimentoCalculo.quitarComDescontoTotal(receber("100.00", "0"), HOJE, v("100.00"), null, null, v("100.00"), null, HOJE))
                .isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> RecebimentoCalculo.quitarComDescontoTotal(receber("100.00", "0"), HOJE.plusDays(1), v("100.00"), null, null, v("100.00"), "Motivo ok", HOJE))
                .isInstanceOf(ItemInvalidoException.class);
        ContaReceber quitado = receber("100.00", "100.00");
        assertThatThrownBy(() -> RecebimentoCalculo.quitarComDescontoTotal(quitado, HOJE, v("100.00"), null, null, v("100.00"), "Motivo ok", HOJE))
                .isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void receberTotalZeroSemDescontoTotalContinuaRecusadoNoCaminhoNormal() {
        // caminho normal (com banco): total zero só ocorre com desconto total, que não passa por aqui
        Banco b = new Banco();
        b.setAtivo(true);
        FormaPagamento f = new FormaPagamento();
        f.setAtivo(true);
        assertThatThrownBy(() -> RecebimentoCalculo.receber(receber("100.00", "0"), b, f, HOJE, v("100.00"), null, null, v("100.00"), null, null, HOJE))
                .isInstanceOf(ItemInvalidoException.class).hasMessage("O valor total do recebimento deve ser maior que zero.");
    }

    @Test
    void estornoDoDescontoTotalReabreOSaldoSemMovimentacao() {
        ContaReceber t = receber("100.00", "0");
        ContaReceberRecebimento r = RecebimentoCalculo.quitarComDescontoTotal(t, HOJE, v("100.00"), null, null, v("100.00"), "Acordo comercial", HOJE);
        RecebimentoCalculo.estornarSemBanco(r, "Lançado por engano", null, LocalDateTime.now());
        assertThat(r.isEstornada()).isTrue();
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.ABERTO);
        assertThat(t.getValorRecebido()).isEqualByComparingTo("0");
    }

    // ---- pagar ----

    @Test
    void pagarQuitaComDescontoTotalEEstornaSemBanco() {
        ContaPagar t = pagar("200.00", "50.00");
        ContaPagarPagamento p = PagamentoCalculo.quitarComDescontoTotal(t, HOJE, v("150.00"), null, null, v("150.00"), "Desconto do fornecedor", HOJE);
        assertThat(p.getOrigem()).isEqualTo(ContaPagarPagamento.Origem.DESCONTO);
        assertThat(p.getBanco()).isNull();
        assertThat(p.getFormaPagamento()).isNull();
        assertThat(p.getValorTotal()).isEqualByComparingTo("0");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaPagar.PAGO);
        assertThat(t.getValorPago()).isEqualByComparingTo("200.00");

        PagamentoCalculo.estornarSemBanco(p, "Lançado por engano", null, LocalDateTime.now());
        assertThat(p.isEstornada()).isTrue();
        assertThat(t.getValorPago()).isEqualByComparingTo("50.00");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaPagar.PAGO_PARCIAL);
        assertThatThrownBy(() -> PagamentoCalculo.estornarSemBanco(p, "Outra vez", null, LocalDateTime.now())).isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void pagarRecusaPrincipalParcialEMotivoCurto() {
        assertThatThrownBy(() -> PagamentoCalculo.quitarComDescontoTotal(pagar("200.00", "0"), HOJE, v("100.00"), null, null, v("100.00"), "Motivo ok", HOJE))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("saldo inteiro em aberto");
        assertThatThrownBy(() -> PagamentoCalculo.quitarComDescontoTotal(pagar("200.00", "0"), HOJE, v("200.00"), null, null, v("200.00"), "  ", HOJE))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("pelo menos 5 caracteres");
    }

    // ---- permissão ----

    @Test
    void semAPermissaoNovaARecusaEFormalComAcessoNegado() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("u", "x", List.of(new SimpleGrantedAuthority("CONTA_RECEBER_RECEBER"))));
        assertThatThrownBy(() -> ContaReceberRecebimentoService.exigirPermissaoDescontoTotal("CONTA_RECEBER_DESCONTO_TOTAL"))
                .isInstanceOf(AcessoNegadoException.class).hasMessage("Você não possui permissão para quitar com desconto total.");
    }

    @Test
    void comAPermissaoNovaPassa() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("u", "x", List.of(new SimpleGrantedAuthority("CONTA_PAGAR_DESCONTO_TOTAL"))));
        ContaReceberRecebimentoService.exigirPermissaoDescontoTotal("CONTA_PAGAR_DESCONTO_TOTAL");
        assertThatThrownBy(() -> ContaReceberRecebimentoService.exigirPermissaoDescontoTotal("CONTA_RECEBER_DESCONTO_TOTAL")).isInstanceOf(AcessoNegadoException.class);
    }
}
