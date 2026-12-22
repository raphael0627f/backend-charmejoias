package com.manager.app.indicadorconsignacao;

import com.manager.app.indicadorconsignacao.IndicadorConsignacaoRepository.Filtro;
import com.manager.app.indicadorconsignacao.dto.IndicadorDTOs;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// SQL real dos indicadores sobre um banco DESCARTÁVEL (só roda com -Dindicadores.db.url e -Dindicadores.db.senha); dados fictícios em um esquema próprio, apagado no fim
@EnabledIfSystemProperty(named = "indicadores.db.url", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class IndicadorRegraSqlTest {

    private static final LocalDate HOJE = LocalDate.parse("2026-12-22");
    private final UUID ana = UUID.randomUUID(), bia = UUID.randomUUID();
    private SingleConnectionDataSource fonte;
    private JdbcTemplate sql;
    private IndicadorConsignacaoService service;

    @BeforeAll
    void preparar() {
        fonte = new SingleConnectionDataSource(System.getProperty("indicadores.db.url"), "postgres", System.getProperty("indicadores.db.senha"), true);
        sql = new JdbcTemplate(fonte);
        sql.execute("DROP SCHEMA IF EXISTS teste_indicadores CASCADE");
        sql.execute("CREATE SCHEMA teste_indicadores");
        sql.execute("SET search_path TO teste_indicadores");
        sql.execute("CREATE TABLE clientes (id uuid, codigo varchar, nome varchar)");
        sql.execute("CREATE TABLE enderecos (cliente_id uuid, principal boolean, ibge varchar, municipio varchar)");
        sql.execute("CREATE TABLE consignacoes (id bigint, cliente_id uuid, data_acerto_consignacao date, cancelada boolean)");
        sql.execute("CREATE TABLE consignacoes_produtos (consignacao_id bigint, produto_id uuid, produto_variacao_id bigint, extra boolean, preco numeric, quantidade int)");
        sql.execute("CREATE TABLE acertos_consignacao (id bigint, consignacao_id bigint, desconto numeric, confirmado boolean, created_at timestamp)");
        sql.execute("CREATE TABLE acertos_consignacao_produtos (acerto_consignacao_id bigint, produto_id uuid, produto_variacao_id bigint, extra boolean, quantidade int)");
        sql.execute("CREATE TABLE pre_acertos_consignacao (id bigint, consignacao_id bigint, created_at timestamp)");
        sql.execute("CREATE TABLE conta_receber (id bigint, cliente_id uuid, consignacao_id bigint, acerto_id bigint, pre_acerto_id bigint, valor numeric, valor_recebido numeric, vencimento date, situacao varchar)");
        sql.execute("CREATE TABLE conta_receber_recebimento (conta_receber_id bigint, estornada boolean, data_recebimento date, valor_total numeric, valor_excedente numeric)");
        sql.update("INSERT INTO clientes VALUES (?, 'C1', 'CLIENTE UM'), (?, 'C2', 'CLIENTE DOIS')", ana, bia);

        consignacao(1, ana, "1000", "200"); // pago só pelo pré-acerto
        preAcerto(11, 1);
        titulo(1, 1L, 11L, "800", "800", "2026-12-05", "RECEBIDO"); // ligado ao acerto E ao pré-acerto: recebimentos somados uma vez
        recebimento(1, "505", "0", false); // primeiro pagamento, com 5 de juros
        recebimento(1, "350", "50", false); // segundo pagamento, com 50 de excedente (sai)
        recebimento(1, "100", "0", true); // estornado: não conta
        consignacao(2, bia, "1000", "200"); // acerto em aberto e vencido
        titulo(2, 2L, null, "800", "0", "2026-12-12", "ABERTO");
        consignacao(3, ana, "500", "0"); // parcial vencido
        titulo(3, 3L, null, "500", "400", "2026-11-02", "RECEBIDO_PARCIAL");
        consignacao(4, ana, "0", "0"); // zerado com título
        titulo(4, 4L, null, "1", "1", "2026-12-05", "RECEBIDO");
        recebimento(4, "1", "0", false); // quitado por crédito do cliente: conta como pago
        consignacao(5, bia, "700", "0"); // só título cancelado: fora
        titulo(5, 5L, null, "700", "0", "2026-12-05", "CANCELADO");
        consignacao(7, ana, "300", "0"); // título do acerto recebido, mas o do pré-acerto ainda em aberto (a vencer): fora
        preAcerto(17, 7);
        titulo(7, 7L, null, "100", "100", "2026-12-05", "RECEBIDO");
        titulo(8, null, 17L, "200", "0", "2027-01-05", "ABERTO");
        sql.update("INSERT INTO consignacoes VALUES (6, ?, DATE '2026-12-10', false)", bia); // vencido sem acerto
        preAcerto(16, 6);
        titulo(6, null, 16L, "90", "0", "2026-12-11", "ABERTO");

        service = new IndicadorConsignacaoService(new IndicadorConsignacaoRepository(new NamedParameterJdbcTemplate(fonte)));
    }

    @AfterAll
    void limpar() {
        sql.execute("DROP SCHEMA teste_indicadores CASCADE");
        fonte.destroy();
    }

    private void consignacao(long id, UUID cliente, String vendido, String comissao) {
        UUID produto = UUID.randomUUID();
        sql.update("INSERT INTO consignacoes VALUES (?, ?, DATE '2026-12-10', false)", id, cliente);
        sql.update("INSERT INTO consignacoes_produtos VALUES (?, ?, NULL, false, ?, 1)", id, produto, new BigDecimal(vendido));
        sql.update("INSERT INTO acertos_consignacao VALUES (?, ?, ?, true, TIMESTAMP '2026-12-10 10:00:00')", id, id, new BigDecimal(comissao));
    }

    private void preAcerto(long id, long consignacao) {
        sql.update("INSERT INTO pre_acertos_consignacao VALUES (?, ?, TIMESTAMP '2026-12-01 10:00:00')", id, consignacao);
    }

    private void titulo(long id, Long acerto, Long preAcerto, String valor, String recebido, String vencimento, String situacao) {
        sql.update("INSERT INTO conta_receber VALUES (?, NULL, NULL, ?, ?, ?, ?, CAST(? AS date), ?)", id, acerto, preAcerto, new BigDecimal(valor), new BigDecimal(recebido), vencimento, situacao);
    }

    private void recebimento(long titulo, String total, String excedente, boolean estornada) {
        sql.update("INSERT INTO conta_receber_recebimento VALUES (?, ?, DATE '2026-12-05', ?, ?)", titulo, estornada, new BigDecimal(total), new BigDecimal(excedente));
    }

    private Filtro filtro() {
        return new Filtro(LocalDate.parse("2026-12-01"), HOJE, HOJE, null, null);
    }

    @Test
    void soEntramOsAcertosPagosParcialEEmAbertoFicamFora() {
        IndicadorDTOs.Vendas v = service.resumo(filtro()).vendas();
        assertEquals(2L, v.base().acertos()); // pago pelo pré-acerto e zerado pago
        assertEquals(new BigDecimal("1000.00"), v.valorVendidoTotal());
        assertEquals(new BigDecimal("200.00"), v.comissaoTotal());
        assertEquals(new BigDecimal("403.00"), v.valorPagoMedioPorAcerto()); // (505 + 300 + 1) ÷ 2
        assertEquals(new BigDecimal("806.00"), v.valorPagoMedioPorCliente());
        assertEquals(new BigDecimal("20.0"), v.comissaoMediaPercentual()); // comissão não muda
        IndicadorDTOs.Consignacoes c = service.consignacoes(filtro(), 0, 1);
        assertEquals(2L, c.totalElementos());
        assertEquals(2, c.totalPaginas());
        assertEquals(List.of(4L), c.itens().stream().map(IndicadorDTOs.ConsignacaoAcertada::consignacaoId).toList());
        assertEquals(new BigDecimal("805.00"), service.consignacoes(filtro(), 1, 1).itens().get(0).valorPago());
    }

    @Test
    void inadimplenciaSomaQuitadosEInadimplentesEPagoEhORealDosQuitados() {
        IndicadorDTOs.InadimplenciaPeriodo i = service.inadimplencia(filtro());
        assertEquals(new BigDecimal("2500.00"), i.valorVendidoComInadimplencia()); // 1000 quitados + 1500 inadimplentes
        assertEquals(new BigDecimal("900.00"), i.valorEmAberto());
        assertEquals(new BigDecimal("806.00"), i.valorPago());
        assertEquals(new BigDecimal("67.8"), i.indicePercentual());
        assertEquals(2L, i.quantidadeTitulos());
        assertEquals(List.of("C2", "C1"), i.clientes().stream().map(IndicadorDTOs.ClienteInadimplente::clienteCodigo).toList());
        assertEquals(50L, i.clientes().get(1).maiorAtrasoDias());
        assertEquals(new BigDecimal("500.00"), i.clientes().get(1).valorVendido());
        assertEquals(new BigDecimal("806.00"), i.clientes().get(1).valorPago());
        assertEquals(new BigDecimal("46.3"), i.clientes().get(1).indicePercentual());
        assertEquals(new BigDecimal("100.0"), i.clientes().get(0).indicePercentual());
        assertEquals(1L, i.titulosSemAcerto().quantidadeTitulos());
        assertEquals(new BigDecimal("90.00"), i.titulosSemAcerto().valorEmAberto());
    }

    @Test
    void periodoSemVendasTemIndiceNulo() {
        IndicadorDTOs.InadimplenciaPeriodo i = service.inadimplencia(new Filtro(LocalDate.parse("2025-01-01"), LocalDate.parse("2025-12-31"), HOJE, null, null));
        assertNull(i.indicePercentual());
        assertEquals(0, i.valorVendidoComInadimplencia().signum());
        assertTrue(i.clientes().isEmpty());
    }
}
