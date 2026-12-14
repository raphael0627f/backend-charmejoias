package com.manager.app.pedido;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PedidoProdutoRepository extends JpaRepository<PedidoProduto, Long> {

    // quantidade e valor contam só as unidades não canceladas; pedido CANCELADO mantém os totais originais (senão zeraria)
    @Query("""
            select p.id as pedidoId,
                   count(pp.id) as itensCount,
                   coalesce(sum(case when p.status = com.manager.app.pedido.StatusPedido.CANCELADO then pp.quantidade
                                     else pp.quantidade - coalesce(pp.quantidadeCancelada, 0) end), 0) as quantidadeTotal,
                   coalesce(sum((case when p.status = com.manager.app.pedido.StatusPedido.CANCELADO then pp.quantidade
                                      else pp.quantidade - coalesce(pp.quantidadeCancelada, 0) end) * pp.preco), 0) as valorTotal
            from PedidoProduto pp join pp.pedido p
            where p.id in :pedidoIds
            group by p.id
            """)
    List<PedidoTotaisProjecao> buscarTotais(@Param("pedidoIds") List<Long> pedidoIds);
}
