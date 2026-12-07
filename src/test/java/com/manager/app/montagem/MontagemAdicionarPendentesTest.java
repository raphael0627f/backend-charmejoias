package com.manager.app.montagem;

import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.consignacao.ConsignacaoItemAdicionar;
import com.manager.app.pedido.Pedido;
import com.manager.app.pedido.PedidoProduto;
import com.manager.app.pedido.StatusPedido;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoVariacao;
import com.manager.app.shared.TipoItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class MontagemAdicionarPendentesTest {

    @Mock MontagemMostruarioRepository repository;
    @Mock ConsignacaoService consignacaoService;
    @Mock MontagemItemIncluidoRepository itemRepo;
    @Spy MontagemValidation validation = new MontagemValidation();
    @Spy MontagemConferencia conferencia = new MontagemConferencia(null);
    @InjectMocks MontagemMostruarioService service;

    MontagemMostruario montagem;
    Pedido pedido;
    Consignacao consignacao;
    List<MontagemItemIncluido> banco = new ArrayList<>();
    long seq = 1;
    Produto a = produto(), b = produto();

    static Produto produto() {
        Produto p = new Produto();
        p.setId(UUID.randomUUID());
        p.setAtivo(true);
        return p;
    }

    @BeforeEach
    void setUp() throws Exception {
        var f = MontagemConferencia.class.getDeclaredField("itemIncluidoRepository");
        f.setAccessible(true);
        f.set(conferencia, itemRepo);
        montagem = new MontagemMostruario();
        montagem.setId(1L);
        montagem.setStatus(StatusMontagem.EM_MONTAGEM);
        pedido = new Pedido();
        pedido.setId(5L);
        pedido.setStatus(StatusPedido.SEPARADO);
        pedido.setTipo(TipoItem.PRODUTO);
        pedido.setProdutos(new ArrayList<>());
        montagem.setPedidos(new ArrayList<>(List.of(pedido)));
        consignacao = new Consignacao();
        consignacao.setId(9L);
        consignacao.setProdutos(new ArrayList<>());
        montagem.setConsignacoes(new ArrayList<>(List.of(consignacao)));
        when(repository.findById(1L)).thenReturn(Optional.of(montagem));
        when(itemRepo.findByMontagemId(1L)).thenAnswer(i -> new ArrayList<>(banco));
        // simula o índice único (montagem, item): inserir segundo registro para o mesmo item falha
        when(itemRepo.save(any())).thenAnswer(i -> {
            MontagemItemIncluido r = i.getArgument(0);
            if (r.getId() == null) {
                boolean dup = banco.stream().anyMatch(x -> x.getPedidoProdutoId().equals(r.getPedidoProdutoId()));
                assertFalse(dup, "índice único uq_montagem_item_incluido violado");
                r.setId(seq++);
                banco.add(r);
            }
            return r;
        });
        doAnswer(i -> {
            for (ConsignacaoItemAdicionar x : i.<List<ConsignacaoItemAdicionar>>getArgument(1)) {
                ConsignacaoProduto cp = consignacao.getProdutos().stream()
                        .filter(c -> c.getProduto().getId().equals(x.produtoId())
                                && Objects.equals(c.getProdutoVariacao() != null ? c.getProdutoVariacao().getId() : null, x.produtoVariacaoId()))
                        .findFirst().orElse(null);
                if (cp == null) {
                    cp = new ConsignacaoProduto();
                    Produto p = x.produtoId().equals(a.getId()) ? a : b;
                    cp.setProduto(p);
                    if (x.produtoVariacaoId() != null) { ProdutoVariacao v = new ProdutoVariacao(); v.setId(x.produtoVariacaoId()); cp.setProdutoVariacao(v); }
                    cp.setQuantidade(0);
                    consignacao.getProdutos().add(cp);
                }
                cp.setQuantidade(cp.getQuantidade() + x.quantidade());
            }
            return consignacao;
        }).when(consignacaoService).adicionarProdutos(anyLong(), any());
    }

    PedidoProduto item(long id, Produto p, int qtd) {
        PedidoProduto i = new PedidoProduto();
        i.setId(id);
        i.setProduto(p);
        i.setQuantidade(qtd);
        i.setQuantidadeCancelada(0);
        pedido.adicionarProduto(i);
        return i;
    }

    int faltando() {
        return conferencia.calcular(montagem).produtos().stream().mapToInt(l -> l.faltando()).sum();
    }

    void incluir() {
        service.adicionarPendentes(1L, 9L);
    }

    @Test
    void reinclusaoAposTrocaDeVinculoInclui() {
        PedidoProduto it = item(1, a, 2);
        incluir();
        assertEquals(0, faltando());
        it.setProduto(b);
        assertEquals(2, faltando());
        incluir();
        assertEquals(0, faltando());
        assertEquals(1, banco.size());
        assertEquals(b.getId(), banco.get(0).getProdutoId());
    }

    @Test
    void reinclusaoAposProdutoRemovidoDaConsignacao() {
        item(1, a, 4);
        incluir();
        consignacao.getProdutos().get(0).setQuantidade(1); // saíram 3
        assertEquals(3, faltando());
        incluir();
        assertEquals(0, faltando());
        assertEquals(1, banco.size());
        assertEquals(4, banco.get(0).getQuantidade());
        assertEquals(4, consignacao.getProdutos().get(0).getQuantidade());
    }

    @Test
    void trocaDeVariacaoAParaB() {
        PedidoProduto it = item(1, a, 2);
        ProdutoVariacao va = new ProdutoVariacao(); va.setId(10L); it.setProdutoVariacao(va);
        incluir();
        ProdutoVariacao vb = new ProdutoVariacao(); vb.setId(11L); it.setProdutoVariacao(vb);
        assertEquals(2, faltando());
        incluir();
        assertEquals(0, faltando());
        assertEquals(11L, banco.get(0).getProdutoVariacaoId());
        assertEquals(1, banco.size());
    }

    @Test
    void trocaAparaBparaA() {
        PedidoProduto it = item(1, a, 2);
        incluir();
        it.setProduto(b);
        incluir();
        it.setProduto(a);
        // consignação tem 2 de A e 2 de B; registro agora é de B -> A volta pendente
        assertEquals(2, faltando());
        incluir();
        assertEquals(0, faltando());
        assertEquals(1, banco.size());
    }

    @Test
    void doisItensDoMesmoProdutoNaMesmaConsignacao() {
        item(1, a, 2);
        item(2, a, 2);
        incluir();
        assertEquals(0, faltando());
        consignacao.getProdutos().get(0).setQuantidade(3); // sai 1: o mais recente perde
        assertEquals(1, faltando());
        incluir();
        assertEquals(0, faltando());
        assertEquals(2, banco.size());
    }

    @Test
    void legadoComPendenteEhAtualizadoSemDuplicar() {
        item(1, a, 4);
        MontagemItemIncluido legado = new MontagemItemIncluido();
        legado.setId(seq++); legado.setMontagemId(1L); legado.setConsignacaoId(9L); legado.setPedidoProdutoId(1L); legado.setQuantidade(1);
        legado.setCreatedAt(java.time.LocalDateTime.now().minusDays(1));
        banco.add(legado);
        consignacao.getProdutos().add(cp(a, 1));
        assertEquals(3, faltando());
        incluir();
        assertEquals(1, banco.size());
        assertEquals(4, legado.getQuantidade());
        assertEquals(a.getId(), legado.getProdutoId());
        assertEquals(0, faltando());
    }

    @Test
    void montagemConcluidaNaoPodeIncluir() {
        item(1, a, 2);
        montagem.setStatus(StatusMontagem.CONCLUIDA);
        assertThrows(RuntimeException.class, this::incluir);
        assertTrue(banco.isEmpty());
    }

    ConsignacaoProduto cp(Produto p, int q) {
        ConsignacaoProduto c = new ConsignacaoProduto(); c.setProduto(p); c.setQuantidade(q); return c;
    }
}
