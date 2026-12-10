package com.manager.app.pedido;

import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

// cancelar item: recusado em pedido ENVIADO e CANCELADO; demais status seguem como antes
@ExtendWith(MockitoExtension.class)
class PedidoCancelarItemStatusTest {

    @Mock PedidoRepository repository;
    @Spy PedidoValidation validation = new PedidoValidation();
    @InjectMocks PedidoService service;

    private PedidoProduto prepara(StatusPedido status, int quantidade) {
        Pedido pedido = new Pedido();
        pedido.setId(1L);
        pedido.setStatus(status);
        pedido.setProdutos(new ArrayList<>());
        PedidoProduto item = new PedidoProduto();
        item.setId(10L);
        item.setQuantidade(quantidade);
        item.setQuantidadeCancelada(0);
        pedido.adicionarProduto(item);
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        return item;
    }

    @Test
    void pedidoEnviadoNaoAdmiteCancelarItem() {
        PedidoProduto item = prepara(StatusPedido.ENVIADO, 3);
        ItemInvalidoException e = assertThrows(ItemInvalidoException.class, () -> service.cancelarItem(1L, 10L, 1, "motivo valido"));
        assertEquals("Não é possível cancelar itens de um pedido enviado. Id: 1", e.getMessage());
        assertEquals(0, item.getQuantidadeCancelada());
    }

    @Test
    void pedidoCanceladoNaoAdmiteCancelarItem() {
        PedidoProduto item = prepara(StatusPedido.CANCELADO, 3);
        ItemInvalidoException e = assertThrows(ItemInvalidoException.class, () -> service.cancelarItem(1L, 10L, 1, "motivo valido"));
        assertEquals("Não é possível cancelar itens de um pedido cancelado. Id: 1", e.getMessage());
        assertEquals(0, item.getQuantidadeCancelada());
    }

    @Test
    void demaisStatusContinuamCancelandoOItem() {
        for (StatusPedido status : new StatusPedido[]{StatusPedido.PRODUCAO, StatusPedido.PENDENTE, StatusPedido.SEPARACAO, StatusPedido.SEPARADO}) {
            PedidoProduto item = prepara(status, 3);
            assertDoesNotThrow(() -> service.cancelarItem(1L, 10L, 1, "motivo valido"), status.name());
            assertEquals(1, item.getQuantidadeCancelada(), status.name());
        }
    }

    @Test
    void cancelarTodosOsItensCancelaOPedidoComoAntes() {
        PedidoProduto item = prepara(StatusPedido.SEPARACAO, 2);
        Pedido pedido = item.getPedido();
        service.cancelarItem(1L, 10L, 2, "motivo valido");
        assertEquals(StatusPedido.CANCELADO, pedido.getStatus());
        assertTrue(pedido.getMotivoCancelamento().startsWith("Todos os itens foram cancelados"));
    }
}
