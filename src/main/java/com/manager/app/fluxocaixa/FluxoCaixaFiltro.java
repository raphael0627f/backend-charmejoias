package com.manager.app.fluxocaixa;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// filtros do fluxo de caixa. Cada filtro de categoria vale só para o seu lado (receitas x despesas); centro de custo e cliente valem para os dois
// (o título a pagar do cliente é a devolução); favorecido vale só para contas a pagar e, informado, retira as contas a receber.
public record FluxoCaixaFiltro(LocalDate inicio, LocalDate fim, List<Long> bancoIds, List<Long> categoriaReceitaIds, List<Long> categoriaDespesaIds,
                               List<Long> centroCustoIds, UUID clienteId, String favorecido, List<Long> formaPagamentoIds) {

    public FluxoCaixaFiltro {
        bancoIds = bancoIds == null ? List.of() : List.copyOf(bancoIds);
        categoriaReceitaIds = categoriaReceitaIds == null ? List.of() : List.copyOf(categoriaReceitaIds);
        categoriaDespesaIds = categoriaDespesaIds == null ? List.of() : List.copyOf(categoriaDespesaIds);
        centroCustoIds = centroCustoIds == null ? List.of() : List.copyOf(centroCustoIds);
        formaPagamentoIds = formaPagamentoIds == null ? List.of() : List.copyOf(formaPagamentoIds);
        favorecido = favorecido == null || favorecido.isBlank() ? null : favorecido.trim();
    }

    // compatibilidade: sem filtro de forma de pagamento
    public FluxoCaixaFiltro(LocalDate inicio, LocalDate fim, List<Long> bancoIds, List<Long> categoriaReceitaIds, List<Long> categoriaDespesaIds,
                            List<Long> centroCustoIds, UUID clienteId, String favorecido) {
        this(inicio, fim, bancoIds, categoriaReceitaIds, categoriaDespesaIds, centroCustoIds, clienteId, favorecido, null);
    }

    // a forma de pagamento só existe nas movimentações realizadas: com o filtro ativo, previsto e atrasado (títulos em aberto) saem do resultado
    public boolean temFiltroDeForma() {
        return !formaPagamentoIds.isEmpty();
    }

    public boolean incluiReceber() {
        return favorecido == null;
    }

    // saldos só fazem sentido sem filtros que recortam títulos (a movimentação bancária não tem categoria, centro de custo, cliente, favorecido nem forma de pagamento)
    public boolean temFiltroDeTitulo() {
        return !categoriaReceitaIds.isEmpty() || !categoriaDespesaIds.isEmpty() || !centroCustoIds.isEmpty() || clienteId != null || favorecido != null
                || !formaPagamentoIds.isEmpty();
    }

    public FluxoCaixaFiltro comPeriodo(LocalDate novoInicio, LocalDate novoFim) {
        return new FluxoCaixaFiltro(novoInicio, novoFim, bancoIds, categoriaReceitaIds, categoriaDespesaIds, centroCustoIds, clienteId, favorecido, formaPagamentoIds);
    }
}
