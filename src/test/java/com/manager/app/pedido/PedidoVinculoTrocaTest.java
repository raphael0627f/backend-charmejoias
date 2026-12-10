package com.manager.app.pedido;

import com.manager.app.categoria.Categoria;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PedidoVinculoTrocaTest {

    @Mock PedidoRepository repository;
    @Mock ProdutoService produtoService;
    @Spy PedidoValidation validation = new PedidoValidation();
    @InjectMocks PedidoService service;

    Pedido pedido;

    @BeforeEach
    void setUp() {
        pedido = new Pedido();
        pedido.setId(1L);
        pedido.setStatus(StatusPedido.SEPARACAO);
        pedido.setProdutos(new ArrayList<>());
    }

    private static Produto produto(long categoriaId) {
        Produto p = new Produto();
        p.setId(UUID.randomUUID());
        p.setNome("P" + categoriaId);
        p.setAtivo(true);
        p.setVariacoes(new ArrayList<>());
        Categoria c = new Categoria();
        c.setId(categoriaId);
        p.setCategoria(c);
        return p;
    }

    private PedidoProduto item(long id, Produto produto, String descricao, int qtd) {
        PedidoProduto i = new PedidoProduto();
        i.setId(id);
        i.setProduto(produto);
        i.setDescricao(descricao);
        i.setQuantidade(qtd);
        i.setQuantidadeCancelada(0);
        pedido.adicionarProduto(i);
        return i;
    }

    private void vincula(PedidoProduto item, Produto novo, Integer qtd) {
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(produtoService.findByIdAndAtivo(novo.getId())).thenReturn(novo);
        service.vincularProdutoItem(1L, item.getId(), novo.getId(), null, qtd);
    }

    @Test
    void itemDaBandejaTrocadoPorProdutoDeOutraCategoriaPodeSerTrocadoDeNovo() {
        PedidoProduto it = item(10, produto(PedidoValidation.CATEGORIA_VINCULAVEL_ID), null, 2);
        vincula(it, produto(99), null);
        assertTrue(it.isAceitaTrocaVinculo());
        assertTrue(validation.itemAceitaVinculo(it));
        assertDoesNotThrow(() -> validation.validarVinculoProduto(pedido, it));
    }

    @Test
    void avulsoTrocadoEhRetrocado() {
        PedidoProduto it = item(11, null, "colar", 1);
        vincula(it, produto(99), null);
        it.setDescricao(null); // mesmo sem descricao, a marca mantem a troca liberada
        assertTrue(validation.itemAceitaVinculo(it));
        vincula(it, produto(50), null);
        assertSame(50L, it.getProduto().getCategoria().getId() == 50L ? 50L : null);
    }

    @Test
    void divisaoParcialHerdaAMarca() {
        PedidoProduto it = item(12, null, "anel", 3);
        vincula(it, produto(99), 1);
        assertEquals(2, pedido.getProdutos().size());
        PedidoProduto novo = pedido.getProdutos().get(1);
        assertTrue(novo.isAceitaTrocaVinculo());
        assertTrue(validation.itemAceitaVinculo(novo));
    }

    @Test
    void produtoComumNuncaTrocadoContinuaBloqueado() {
        PedidoProduto it = item(13, produto(99), null, 1);
        assertFalse(it.isAceitaTrocaVinculo());
        assertFalse(validation.itemAceitaVinculo(it));
        ItemInvalidoException e = assertThrows(ItemInvalidoException.class, () -> validation.validarVinculoProduto(pedido, it));
        assertTrue(e.getMessage().contains("não pode ser trocado na separação"));
    }

    @Test
    void pedidoForaDeSeparacaoContinuaBloqueado() {
        PedidoProduto it = item(14, null, "brinco", 1);
        it.setAceitaTrocaVinculo(true);
        pedido.setStatus(StatusPedido.SEPARADO);
        assertThrows(ItemInvalidoException.class, () -> validation.validarVinculoProduto(pedido, it));
    }

    // ---- vínculo obrigatório do item de bandeja ----

    @Test
    void itemDeBandejaPendenteNaoPodeSerSeparadoNemAvancarParaSeparado() {
        PedidoProduto it = item(20, produto(PedidoValidation.CATEGORIA_VINCULAVEL_ID), null, 2);
        assertTrue(PedidoValidation.vinculoPendente(it));
        ItemInvalidoException e = assertThrows(ItemInvalidoException.class, () -> validation.validarItemVinculado(pedido, it));
        assertEquals("O item de bandeja \"P15\" do pedido 1 precisa ser vinculado a um produto cadastrado antes de ser separado.", e.getMessage());
        assertThrows(ItemInvalidoException.class, () -> validation.validarTodosSeparados(pedido));
    }

    @Test
    void itemDeBandejaVinculadoOuProdutoComumNaoEstaPendente() {
        PedidoProduto it = item(21, produto(PedidoValidation.CATEGORIA_VINCULAVEL_ID), null, 2);
        vincula(it, produto(99), null);
        assertFalse(PedidoValidation.vinculoPendente(it));
        assertDoesNotThrow(() -> validation.validarItemVinculado(pedido, it));
        assertFalse(PedidoValidation.vinculoPendente(item(22, produto(99), null, 1)));
        assertFalse(PedidoValidation.vinculoPendente(item(23, produto(99), "anel", 1))); // vindo de avulso
        assertTrue(PedidoValidation.vinculoPendente(item(24, null, "colar", 1))); // avulso
    }

    @Test
    void itemDeBandejaJaSeparadoNuncaEhBloqueadoAoAvancar() {
        PedidoProduto it = item(25, produto(PedidoValidation.CATEGORIA_VINCULAVEL_ID), null, 2);
        it.setSeparado(true);
        assertDoesNotThrow(() -> validation.validarTodosSeparados(pedido));
    }

    @Test
    void divisaoParcialDeBandejaDeixaASobraPendenteENaoSeparada() {
        PedidoProduto it = item(26, produto(PedidoValidation.CATEGORIA_VINCULAVEL_ID), null, 5);
        it.setSeparado(true);
        vincula(it, produto(99), 2);
        assertEquals(3, it.getQuantidade());
        assertFalse(it.isSeparado());
        assertTrue(PedidoValidation.vinculoPendente(it));
        PedidoProduto novo = pedido.getProdutos().get(1);
        assertEquals(2, novo.getQuantidade());
        assertFalse(PedidoValidation.vinculoPendente(novo));
        // a sobra sem vínculo bloqueia o avanço
        novo.setSeparado(true);
        assertThrows(ItemInvalidoException.class, () -> validation.validarTodosSeparados(pedido));
    }
}
