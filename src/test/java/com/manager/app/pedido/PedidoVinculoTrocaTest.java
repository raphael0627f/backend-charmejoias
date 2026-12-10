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

    // ---------- vínculo em lote (tudo ou nada) ----------

    private static com.manager.app.pedido.dto.PedidoItemProdutoRequestDTO linha(Produto p, Integer qtd) {
        var r = new com.manager.app.pedido.dto.PedidoItemProdutoRequestDTO();
        r.setProdutoId(p.getId());
        r.setQuantidade(qtd);
        return r;
    }

    private void prepara(Produto... produtos) {
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        for (Produto p : produtos) when(produtoService.findByIdAndAtivo(p.getId())).thenReturn(p);
    }

    @Test
    void loteDivideOItemEDeixaASobraComoAvulso() {
        PedidoProduto it = item(20, null, "bandeja", 10);
        Produto a = produto(15), b = produto(15), c = produto(15);
        prepara(a, b, c);

        service.vincularProdutosItem(1L, 20L, java.util.List.of(linha(a, 4), linha(b, 3), linha(c, 2)));

        assertEquals(4, pedido.getProdutos().size());
        assertEquals(1, it.getQuantidade());
        assertNull(it.getProduto());
        assertEquals(java.util.List.of(4, 3, 2), pedido.getProdutos().stream().filter(p -> p.getProduto() != null).map(PedidoProduto::getQuantidade).toList());
        assertTrue(pedido.getProdutos().stream().filter(p -> p.getProduto() != null).allMatch(PedidoProduto::isAceitaTrocaVinculo));
    }

    @Test
    void loteComSomaIgualADisponivelVinculaOProprioItemNoUltimo() {
        PedidoProduto it = item(21, null, "bandeja", 5);
        Produto a = produto(15), b = produto(15);
        prepara(a, b);

        service.vincularProdutosItem(1L, 21L, java.util.List.of(linha(a, 3), linha(b, 2)));

        assertEquals(2, pedido.getProdutos().size());
        assertSame(b, it.getProduto());
        assertEquals(2, it.getQuantidade());
    }

    @Test
    void loteQueUltrapassaODisponivelNaoAlteraNada() {
        PedidoProduto it = item(22, null, "bandeja", 10);
        it.setQuantidadeCancelada(2);
        Produto a = produto(15), b = produto(15);
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        ItemInvalidoException e = assertThrows(ItemInvalidoException.class,
                () -> service.vincularProdutosItem(1L, 22L, java.util.List.of(linha(a, 5), linha(b, 4))));

        assertTrue(e.getMessage().contains("ultrapassa as unidades disponíveis do item (8)"));
        assertEquals(1, pedido.getProdutos().size());
        assertEquals(10, it.getQuantidade());
        assertNull(it.getProduto());
    }

    @Test
    void loteRecusaProdutoRepetidoQuantidadeInvalidaEListaVazia() {
        item(23, null, "bandeja", 10);
        Produto a = produto(15);
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThrows(ItemInvalidoException.class, () -> service.vincularProdutosItem(1L, 23L, java.util.List.of(linha(a, 1), linha(a, 2))));
        assertThrows(ItemInvalidoException.class, () -> service.vincularProdutosItem(1L, 23L, java.util.List.of(linha(a, 0))));
        assertThrows(ItemInvalidoException.class, () -> service.vincularProdutosItem(1L, 23L, java.util.List.of(linha(a, null))));
        assertThrows(ItemInvalidoException.class, () -> service.vincularProdutosItem(1L, 23L, java.util.List.of()));
        assertEquals(1, pedido.getProdutos().size());
    }

    @Test
    void loteMantemAsRegrasDoVinculoIndividual() {
        Produto a = produto(15);
        // produto comum não trocável
        item(24, produto(99), null, 3);
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        assertThrows(ItemInvalidoException.class, () -> service.vincularProdutosItem(1L, 24L, java.util.List.of(linha(a, 1))));
        // pedido fora de separação
        item(25, null, "bandeja", 3);
        pedido.setStatus(StatusPedido.PENDENTE);
        assertThrows(ItemInvalidoException.class, () -> service.vincularProdutosItem(1L, 25L, java.util.List.of(linha(a, 1))));
    }

    @Test
    void loteComProdutoInativoNoMeioNaoDeixaVinculoParcial() {
        PedidoProduto it = item(26, null, "bandeja", 10);
        Produto a = produto(15), inativo = produto(15);
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(produtoService.findByIdAndAtivo(a.getId())).thenReturn(a);
        when(produtoService.findByIdAndAtivo(inativo.getId())).thenThrow(new ItemInvalidoException("Produto inativo."));

        assertThrows(ItemInvalidoException.class, () -> service.vincularProdutosItem(1L, 26L, java.util.List.of(linha(a, 2), linha(inativo, 2))));

        // tudo é validado antes de alterar: nada foi vinculado nem dividido
        assertEquals(1, pedido.getProdutos().size());
        assertEquals(10, it.getQuantidade());
        assertNull(it.getProduto());
    }
}
