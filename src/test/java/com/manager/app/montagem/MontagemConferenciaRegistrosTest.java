package com.manager.app.montagem;

import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.pedido.Pedido;
import com.manager.app.pedido.PedidoProduto;
import com.manager.app.pedido.StatusPedido;
import com.manager.app.produto.Produto;
import com.manager.app.shared.TipoItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MontagemConferenciaRegistrosTest {

    MontagemItemIncluidoRepository repo = mock(MontagemItemIncluidoRepository.class);
    MontagemConferencia conferencia = new MontagemConferencia(repo);
    MontagemMostruario montagem;
    Pedido pedido;
    Consignacao consignacao;
    Produto a = produto(), b = produto();
    List<MontagemItemIncluido> registros = new ArrayList<>();
    long seq = 1;

    static Produto produto() {
        Produto p = new Produto();
        p.setId(UUID.randomUUID());
        return p;
    }

    @BeforeEach
    void setUp() {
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
        when(repo.findByMontagemId(1L)).thenReturn(registros);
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

    void naConsignacao(Produto p, int qtd) {
        ConsignacaoProduto cp = new ConsignacaoProduto();
        cp.setProduto(p);
        cp.setQuantidade(qtd);
        consignacao.getProdutos().add(cp);
    }

    void extraNaConsignacao(Produto p, int qtd) {
        ConsignacaoProduto cp = new ConsignacaoProduto();
        cp.setProduto(p);
        cp.setQuantidade(qtd);
        cp.setExtra(true);
        consignacao.getProdutos().add(cp);
    }

    MontagemItemIncluido registro(long itemId, Produto p, int qtd, int minuto) {
        MontagemItemIncluido r = new MontagemItemIncluido();
        r.setId(seq++);
        r.setMontagemId(1L);
        r.setConsignacaoId(9L);
        r.setPedidoProdutoId(itemId);
        r.setQuantidade(qtd);
        r.setProdutoId(p != null ? p.getId() : null);
        r.setCreatedAt(LocalDateTime.of(2026, 12, 1, 10, minuto));
        registros.add(r);
        return r;
    }

    int pendente() {
        return conferencia.itensPendentes(montagem).stream().mapToInt(MontagemConferencia.ItemPendente::pendente).sum();
    }

    @Test
    void trocaDeVinculoAposInclusaoVoltaAPendente() {
        PedidoProduto it = item(1, a, 2);
        naConsignacao(a, 2);
        registro(1, a, 2, 0);
        assertEquals(0, pendente());
        it.setProduto(b);
        assertEquals(2, pendente());
    }

    @Test
    void reinclusaoAposTrocaNaoDuplicaContagem() {
        PedidoProduto it = item(1, a, 2);
        naConsignacao(a, 2);
        registro(1, a, 2, 0);
        it.setProduto(b);
        naConsignacao(b, 2);
        registro(1, b, 2, 5); // novo registro valido
        assertEquals(0, pendente());
    }

    @Test
    void produtoRemovidoDaConsignacaoFicaPendenteProporcional() {
        item(1, a, 4);
        naConsignacao(a, 1); // entraram 4, hoje so existe 1
        registro(1, a, 4, 0);
        assertEquals(3, pendente());
    }

    @Test
    void consignacaoComTresPedidoQuatroInclui4EFicaVerde() {
        item(1, a, 4);
        naConsignacao(a, 3);
        assertEquals(4, pendente());
        naConsignacao(a, 4); // somado: 7
        consignacao.getProdutos().remove(0);
        registro(1, a, 4, 0);
        assertEquals(0, pendente());
    }

    @Test
    void excedenteComVariosRegistrosReduzOsMaisRecentes() {
        item(1, a, 2);
        item(2, a, 2);
        naConsignacao(a, 3);
        registro(1, a, 2, 0);
        registro(2, a, 2, 1);
        List<MontagemConferencia.ItemPendente> r = conferencia.itensPendentes(montagem);
        assertEquals(0, r.get(0).pendente());
        assertEquals(1, r.get(1).pendente());
    }

    @Test
    void registroLegadoContinuaIgual() {
        item(1, a, 2);
        registro(1, null, 2, 0); // sem produto gravado, nada na consignacao
        assertEquals(0, pendente());
    }

    @Test
    void montagemConcluidaNaoMuda() {
        PedidoProduto it = item(1, a, 2);
        registro(1, a, 2, 0);
        it.setProduto(b);
        montagem.setStatus(StatusMontagem.CONCLUIDA);
        assertEquals(0, pendente());
    }

    @Test
    void consignacaoDesvinculadaDaMontagemNaoConta() {
        item(1, a, 2);
        naConsignacao(a, 2);
        registro(1, a, 2, 0);
        montagem.getConsignacoes().clear();
        assertEquals(2, pendente());
    }

    // produtos extras (2D) nunca contam na conferência: mesmo produto como normal e como extra
    @Test
    void extraDoMesmoProdutoNaoEscondePendente() {
        item(1, a, 4);
        naConsignacao(a, 1);       // entraram 4, hoje só existe 1 normal
        extraNaConsignacao(a, 3);  // o extra NÃO pode "completar" os 4
        registro(1, a, 4, 0);
        assertEquals(3, pendente());
    }

    @Test
    void soExtraNaConsignacaoDeixaTudoPendenteESemSobra() {
        item(1, a, 2);
        extraNaConsignacao(a, 5);
        assertEquals(2, pendente());
        registro(1, a, 2, 0);
        assertEquals(2, pendente());
        assertEquals(0, conferencia.sobrasRegistros(montagem).size());
    }

    @Test
    void extraNaoGeraSobraFalsaNemInflaOValido() {
        PedidoProduto it = item(1, a, 2);
        naConsignacao(a, 2);
        extraNaConsignacao(a, 4);
        registro(1, a, 2, 0);
        assertEquals(0, pendente());
        it.setQuantidadeCancelada(2); // pedido deixou de justificar: sobra é só o que há de normal (2), nunca 6
        List<MontagemConferencia.SobraRegistro> sobras = conferencia.sobrasRegistros(montagem);
        assertEquals(1, sobras.size());
        assertEquals(2, sobras.get(0).quantidade());
    }
}
