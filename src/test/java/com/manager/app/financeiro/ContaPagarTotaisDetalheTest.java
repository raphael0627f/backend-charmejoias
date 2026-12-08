package com.manager.app.financeiro;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// card "Valores" do detalhe a pagar: somas das baixas não estornadas e fechamento valor a pagar = valor pago + valor em aberto
class ContaPagarTotaisDetalheTest {

    private static BigDecimal v(String s) {
        return new BigDecimal(s);
    }

    private static ContaPagarPagamento pagamento(String principal, String juros, String multa, String desconto, String total, boolean estornado) {
        ContaPagarPagamento p = new ContaPagarPagamento();
        p.setId(Long.valueOf(total.replace(".", "")));
        p.setValorPrincipal(v(principal));
        p.setJuros(v(juros));
        p.setMulta(v(multa));
        p.setDesconto(v(desconto));
        p.setValorTotal(v(total));
        p.setEstornada(estornado);
        Banco b = new Banco();
        b.setId(1L);
        p.setBanco(b);
        FormaPagamento f = new FormaPagamento();
        f.setId(1L);
        p.setFormaPagamento(f);
        return p;
    }

    @Test
    void somaSoOsPagamentosAtivosEOCardFecha() {
        ContaPagar c = new ContaPagar();
        c.setId(1L);
        c.setValor(v("100"));
        c.setValorPago(v("40"));
        c.setSituacao(SituacaoContaPagar.PAGO_PARCIAL);
        c.setEmissao(LocalDate.now());
        c.setVencimento(LocalDate.now());
        CategoriaDespesa cat = new CategoriaDespesa();
        cat.setId(1L);
        c.setCategoria(cat);
        c.definirEncargosPrevistos(EncargosPrevistos.de(v("10"), v("5"), v("2")));
        var mapper = new ContaPagarMapper(mock(FinanceiroMapper.class), mock(ExcedenteAcertoRepository.class));

        var d = mapper.detalhe(c, LocalDate.now(), List.of(pagamento("40", "3", "5", "1", "47", false), pagamento("60", "9", "9", "9", "69", true)),
                List.of(), List.of(), Map.of(), Map.of(), List.of(), null, Map.of());

        assertThat(d.totalPago()).isEqualByComparingTo("47");
        assertThat(d.totalPrincipal()).isEqualByComparingTo("40");
        assertThat(d.totalJuros()).isEqualByComparingTo("3");
        assertThat(d.totalMulta()).isEqualByComparingTo("5");
        assertThat(d.totalDesconto()).isEqualByComparingTo("1");
        BigDecimal juros = d.totalJuros().add(d.jurosPrevistoRestante());
        BigDecimal multa = d.totalMulta().add(d.multaPrevistaRestante());
        BigDecimal descontos = d.totalDesconto().add(d.descontoPrevistoRestante());
        BigDecimal aPagar = d.valor().add(juros).add(multa).subtract(descontos);
        assertThat(aPagar).isEqualByComparingTo(d.totalPago().add(d.totalPrevisto()));
    }
}
