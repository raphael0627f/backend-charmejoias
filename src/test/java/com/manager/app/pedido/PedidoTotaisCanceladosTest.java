package com.manager.app.pedido;

import com.manager.app.pedido.PedidoRelatorioService.OrdemSeparacao;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

// totais dos relatórios contam só as unidades não canceladas, exceto em pedido CANCELADO
class PedidoTotaisCanceladosTest {

    private final PedidoRelatorioService service = new PedidoRelatorioService(mock(PedidoRepository.class), mock(com.manager.app.configuracao.ConfiguracaoEmpresaService.class));

    private static PedidoProduto item(int quantidade, int cancelada) {
        PedidoProduto item = new PedidoProduto();
        item.setQuantidade(quantidade);
        item.setQuantidadeCancelada(cancelada);
        item.setPreco(new BigDecimal("10.00"));
        item.setDescricao("Item");
        return item;
    }

    private static Pedido pedido(StatusPedido status, PedidoProduto... itens) {
        Pedido pedido = new Pedido();
        pedido.setId(1L);
        pedido.setStatus(status);
        pedido.getProdutos().addAll(List.of(itens));
        return pedido;
    }

    @Test
    void separacaoEResumoFinalContamSoAsUnidadesNaoCanceladas() {
        Pedido p = pedido(StatusPedido.SEPARACAO, item(20, 18), item(5, 5), item(2, 0));
        var grupo = service.montarLinhasGrupo(List.of(p), OrdemSeparacao.PRODUTO);
        assertEquals(List.of(2, 2), grupo.stream().map(l -> l.getQtdProduto()).toList());
        assertEquals("4", service.montarLinhasFinal(List.of(p)).get(0).getQtdTotalProdutos());
    }

    @Test
    void pedidoCanceladoMantemAsQuantidadesOriginais() {
        Pedido p = pedido(StatusPedido.CANCELADO, item(20, 20), item(2, 0));
        assertEquals(2, service.montarLinhasGrupo(List.of(p), OrdemSeparacao.PRODUTO).size());
        assertEquals("22", service.montarLinhasFinal(List.of(p)).get(0).getQtdTotalProdutos());
    }
}
