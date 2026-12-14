package com.manager.app.indicadorconsignacao;

import com.manager.app.indicadorconsignacao.IndicadorConsignacaoRepository.Filtro;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// números de acerto consideram somente acertos confirmados e pagos, pela data do acerto
class IndicadorConsignacaoCriterioPagoTest {

    private final Filtro filtro = new Filtro(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 31), null, null);

    @SuppressWarnings("unchecked")
    private static String sqlDeLinhaUnica(Consumer<IndicadorConsignacaoRepository> consulta) {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        consulta.accept(new IndicadorConsignacaoRepository(jdbc));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForObject(sql.capture(), any(MapSqlParameterSource.class), any(RowMapper.class));
        return sql.getValue();
    }

    @SuppressWarnings("unchecked")
    private static String sqlDeLista(Consumer<IndicadorConsignacaoRepository> consulta) {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        consulta.accept(new IndicadorConsignacaoRepository(jdbc));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(MapSqlParameterSource.class), any(RowMapper.class));
        return sql.getValue();
    }

    @Test
    void giroConsideraSomenteAcertosPagosInclusiveNaBase() {
        String sql = sqlDeLinhaUnica(r -> r.giro(filtro));
        assertTrue(sql.contains("COUNT(*) AS n"));
        assertTrue(sql.endsWith("FROM ac WHERE pago"));
    }

    @Test
    void demaisNumerosDeAcertoUsamOMesmoCriterio() {
        assertTrue(sqlDeLinhaUnica(r -> r.vendas(filtro)).contains("FROM ac WHERE pago"));
        assertTrue(sqlDeLista(r -> r.vendasPorCliente(filtro)).contains("FROM ac WHERE pago"));
        assertTrue(sqlDeLista(r -> r.vendasPorMes(filtro)).contains("FROM ac WHERE pago"));
        for (String sql : List.of(sqlDeLista(r -> r.itensVendidos(filtro)), sqlDeLista(r -> r.categoriasVendidas(filtro)))) {
            assertTrue(sql.contains("a.confirmado = true"));
            assertTrue(sql.contains("t2.situacao NOT IN ('CANCELADO', 'RECEBIDO')"));
        }
    }
}
