package com.manager.app.financeiro;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// somas dos juros, multa e desconto dos pagamentos NÃO estornados de um título a pagar (base do previsto restante)
public record TotaisPagamento(Long tituloId, BigDecimal juros, BigDecimal multa, BigDecimal desconto) {

    public static final TotaisPagamento ZERO = new TotaisPagamento(null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    public static Map<Long, TotaisPagamento> porTitulo(ContaPagarPagamentoRepository repository, Collection<Long> ids) {
        Map<Long, TotaisPagamento> mapa = new HashMap<>();
        if (!ids.isEmpty()) repository.totaisPorTitulo(ids).forEach(t -> mapa.put(t.tituloId(), t));
        return mapa;
    }

    public static TotaisPagamento de(Map<Long, TotaisPagamento> mapa, Long tituloId) {
        TotaisPagamento t = mapa == null ? null : mapa.get(tituloId);
        return t == null ? ZERO : t;
    }

    // a partir dos pagamentos já carregados (detalhe do título)
    public static TotaisPagamento de(Long tituloId, List<ContaPagarPagamento> pagamentos) {
        BigDecimal juros = BigDecimal.ZERO;
        BigDecimal multa = BigDecimal.ZERO;
        BigDecimal desconto = BigDecimal.ZERO;
        for (ContaPagarPagamento p : pagamentos) {
            if (p.isEstornada()) continue;
            if (p.getJuros() != null) juros = juros.add(p.getJuros());
            if (p.getMulta() != null) multa = multa.add(p.getMulta());
            if (p.getDesconto() != null) desconto = desconto.add(p.getDesconto());
        }
        return new TotaisPagamento(tituloId, juros, multa, desconto);
    }
}
