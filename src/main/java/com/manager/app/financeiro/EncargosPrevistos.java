package com.manager.app.financeiro;

import com.manager.app.shared.exception.ItemInvalidoException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

// juros, multa e desconto previstos no título (receber e pagar): valores digitados, sem percentual nem cálculo por tempo.
// O saldo do título continua abatido só pelo principal; aqui apenas se valida, divide entre parcelas e se calcula o que ainda resta.
public record EncargosPrevistos(BigDecimal juros, BigDecimal multa, BigDecimal desconto) {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA);
    private static final BigDecimal CENTAVO = new BigDecimal("0.01");

    public static final EncargosPrevistos NENHUM = new EncargosPrevistos(ZERO, ZERO, ZERO);

    // o que ainda será cobrado no próximo recebimento/pagamento; total = saldo em aberto + juros + multa - desconto
    public record Restante(BigDecimal juros, BigDecimal multa, BigDecimal desconto, BigDecimal total) {
    }

    // valores do pedido: ausente = o valor atual (zero na criação)
    public static EncargosPrevistos informados(BigDecimal juros, BigDecimal multa, BigDecimal desconto, EncargosPrevistos atual) {
        return new EncargosPrevistos(juros == null ? atual.juros() : PagamentoCalculo.opcional(juros, "juros previstos"),
                multa == null ? atual.multa() : PagamentoCalculo.opcional(multa, "multa prevista"),
                desconto == null ? atual.desconto() : PagamentoCalculo.opcional(desconto, "desconto previsto"));
    }

    public static EncargosPrevistos de(BigDecimal juros, BigDecimal multa, BigDecimal desconto) {
        return new EncargosPrevistos(nz(juros), nz(multa), nz(desconto));
    }

    public boolean vazio() {
        return juros.signum() == 0 && multa.signum() == 0 && desconto.signum() == 0;
    }

    public boolean iguais(EncargosPrevistos o) {
        return juros.compareTo(o.juros) == 0 && multa.compareTo(o.multa) == 0 && desconto.compareTo(o.desconto) == 0;
    }

    // o desconto não pode zerar nem superar valor + juros + multa
    public void validar(BigDecimal valor) {
        if (desconto.signum() > 0 && desconto.compareTo(valor.add(juros).add(multa)) >= 0) {
            throw new ItemInvalidoException("O desconto previsto deve ser inferior à soma do valor, dos juros e da multa.");
        }
    }

    // mesma regra por parcela, identificando qual foi recusada e com quais valores
    public void validarParcela(BigDecimal valor, int numero, int total) {
        if (desconto.signum() > 0 && desconto.compareTo(valor.add(juros).add(multa)) >= 0) {
            throw new ItemInvalidoException("Parcela " + numero + "/" + total + ": o desconto previsto (" + MovimentacaoBancoService.moeda(desconto)
                    + ") deve ser inferior à soma do valor (" + MovimentacaoBancoService.moeda(valor) + "), dos juros (" + MovimentacaoBancoService.moeda(juros)
                    + ") e da multa (" + MovimentacaoBancoService.moeda(multa) + ").");
        }
    }

    // títulos gerados pelo sistema e lançamentos que não admitem previstos
    public void exigirVazio(String mensagem) {
        if (!vazio()) throw new ItemInvalidoException(mensagem);
    }

    // os totais informados são divididos igualmente entre as parcelas; a diferença de centavos fica na última
    public List<EncargosPrevistos> dividir(int quantidade) {
        List<BigDecimal> j = partes(juros, quantidade);
        List<BigDecimal> m = partes(multa, quantidade);
        List<BigDecimal> d = partes(desconto, quantidade);
        List<EncargosPrevistos> lista = new ArrayList<>();
        for (int i = 0; i < quantidade; i++) lista.add(new EncargosPrevistos(j.get(i), m.get(i), d.get(i)));
        return lista;
    }

    private static List<BigDecimal> partes(BigDecimal total, int quantidade) {
        BigDecimal base = total.divide(BigDecimal.valueOf(quantidade), CalculoFinanceiro.ESCALA, RoundingMode.DOWN);
        List<BigDecimal> valores = new ArrayList<>();
        for (int i = 0; i < quantidade - 1; i++) valores.add(base);
        valores.add(total.subtract(base.multiply(BigDecimal.valueOf(quantidade - 1L))));
        return valores;
    }

    // restante = max(0, previsto - aplicado nos recebimentos/pagamentos não estornados); título sem saldo não tem restante.
    // O desconto restante é limitado para que o total previsto nunca zere nem fique negativo.
    public Restante restante(BigDecimal jurosAplicados, BigDecimal multaAplicada, BigDecimal descontoAplicado, BigDecimal saldoEmAberto) {
        BigDecimal saldo = nz(saldoEmAberto);
        if (saldo.signum() <= 0) return new Restante(ZERO, ZERO, ZERO, ZERO);
        BigDecimal j = sobra(juros, jurosAplicados);
        BigDecimal m = sobra(multa, multaAplicada);
        BigDecimal d = sobra(desconto, descontoAplicado).min(saldo.add(j).add(m).subtract(CENTAVO));
        return new Restante(j, m, d, saldo.add(j).add(m).subtract(d));
    }

    private static BigDecimal sobra(BigDecimal previsto, BigDecimal aplicado) {
        BigDecimal r = previsto.subtract(nz(aplicado));
        return r.signum() < 0 ? ZERO : r;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? ZERO : CalculoFinanceiro.arredondar(v);
    }
}
