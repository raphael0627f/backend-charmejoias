package com.manager.app.financeiro;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// ordenação por código do cliente: sem cliente por último, código natural e desempate por número (só na consulta de dados)
class ContaReceberOrdenacaoCodigoTest {

    @SuppressWarnings("unchecked")
    @Test
    void consultaDeDadosOrdenaPorSemClienteCodigoNaturalENumero() {
        CriteriaBuilder cb = mock(CriteriaBuilder.class, RETURNS_DEEP_STUBS);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        Root<ContaReceber> root = mock(Root.class, RETURNS_DEEP_STUBS);
        doReturn(ContaReceber.class).when(query).getResultType();
        Specification<ContaReceber> base = (r, q, c) -> null;

        ContaReceberEspecificacao.ordenadaPorCodigoCliente(base, true).toPredicate(root, query, cb);

        verify(cb).function(eq("lpad"), eq(String.class), any(), any(), any());
        verify(cb, times(3)).asc(any());   // sem cliente, sem número inicial (sempre por último) e desempate pelo número
        verify(cb, times(2)).desc(any());  // número inicial e resto do código, na direção pedida
        verify(query).orderBy(any(jakarta.persistence.criteria.Order.class), any(jakarta.persistence.criteria.Order.class), any(jakarta.persistence.criteria.Order.class),
                any(jakarta.persistence.criteria.Order.class), any(jakarta.persistence.criteria.Order.class));
    }

    @SuppressWarnings("unchecked")
    @Test
    void consultaDeContagemNaoTemOrderBy() {
        CriteriaBuilder cb = mock(CriteriaBuilder.class, RETURNS_DEEP_STUBS);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        Root<ContaReceber> root = mock(Root.class, RETURNS_DEEP_STUBS);
        doReturn(Long.class).when(query).getResultType();

        ContaReceberEspecificacao.ordenadaPorCodigoCliente((r, q, c) -> null, false).toPredicate(root, query, cb);

        verify(query, never()).orderBy(any(jakarta.persistence.criteria.Order[].class));
    }
}
