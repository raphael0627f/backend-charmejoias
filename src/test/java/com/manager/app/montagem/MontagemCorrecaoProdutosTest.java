package com.manager.app.montagem;

import com.manager.app.cliente.Cliente;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoItemAdicionar;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoRepository;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.montagem.dto.MontagemDesvinculoDTOs;
import com.manager.app.montagem.dto.MontagemCorrecaoDTOs;
import com.manager.app.pedido.Pedido;
import com.manager.app.pedido.PedidoProduto;
import com.manager.app.pedido.PedidoRepository;
import com.manager.app.pedido.PedidoService;
import com.manager.app.pedido.StatusPedido;
import com.manager.app.preacerto.PreAcertoConsignacao;
import com.manager.app.preacerto.PreAcertoConsignacaoRepository;
import com.manager.app.produto.Produto;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.TipoItem;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// corrigir produtos da montagem: sobras (retirar) e pendências (somar) de pedidos alterados depois da inclusão
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MontagemCorrecaoProdutosTest {

    @Mock ConsignacaoRepository consignacaoRepository;
    @Mock MontagemMostruarioRepository repository;
    @Mock MontagemItemIncluidoRepository itemRepo;
    @Mock PreAcertoConsignacaoRepository preAcertoRepo;
    @Mock UsuarioAuditorAware auditor;
    @Mock com.manager.app.produto.ProdutoService produtoService;
    @InjectMocks ConsignacaoService consignacaoService;

    MontagemMostruarioService service;
    MontagemMostruario montagem;
    Pedido pedido, outroPedido;
    Consignacao consignacao;
    List<MontagemItemIncluido> banco = new ArrayList<>();
    Produto a = produto(), b = produto();
    long seq = 1;

    static Produto produto() {
        Produto p = new Produto();
        p.setId(UUID.randomUUID());
        p.setNome("Produto");
        p.setPrecoVenda(java.math.BigDecimal.TEN);
        return p;
    }

    @BeforeEach
    void setUp() {
        Cliente cliente = new Cliente();
        cliente.setId(UUID.randomUUID());
        montagem = new MontagemMostruario();
        montagem.setId(1L);
        montagem.setCliente(cliente);
        montagem.setStatus(StatusMontagem.EM_MONTAGEM);
        pedido = novoPedido(5L);
        outroPedido = novoPedido(6L);
        montagem.setPedidos(new ArrayList<>(List.of(pedido, outroPedido)));
        consignacao = new Consignacao();
        consignacao.setId(9L);
        consignacao.setConfirmada(false);
        consignacao.setCancelada(false);
        consignacao.setTipo(TipoItem.PRODUTO);
        consignacao.setProdutos(new ArrayList<>());
        montagem.setConsignacoes(new ArrayList<>(List.of(consignacao)));
        when(repository.findById(1L)).thenReturn(Optional.of(montagem));
        when(consignacaoRepository.findById(9L)).thenReturn(Optional.of(consignacao));
        when(consignacaoRepository.findByIdForUpdate(anyLong())).thenReturn(Optional.of(consignacao));
        when(itemRepo.findByMontagemId(1L)).thenAnswer(i -> new ArrayList<>(banco));
        when(preAcertoRepo.findNaoCanceladosDasConsignacoes(anyCollection())).thenReturn(List.of());
        when(auditor.getCurrentAuditor()).thenReturn(Optional.empty());
        when(produtoService.findByIdAndAtivo(a.getId())).thenReturn(a);
        when(produtoService.findByIdAndAtivo(b.getId())).thenReturn(b);
        when(itemRepo.save(any())).thenAnswer(i -> { MontagemItemIncluido r = i.getArgument(0); if (r.getId() == null) { r.setId(seq++); banco.add(r); } return r; });
        org.mockito.Mockito.doAnswer(i -> { banco.remove(i.<MontagemItemIncluido>getArgument(0)); return null; }).when(itemRepo).delete(any());
        org.mockito.Mockito.doAnswer(i -> { banco.removeAll(i.<Collection<MontagemItemIncluido>>getArgument(0)); return null; })
                .when(itemRepo).deleteAll(anyCollection());
        MontagemConferencia conferencia = new MontagemConferencia(itemRepo);
        service = new MontagemMostruarioService(repository, new MontagemValidation(), null, null, auditor, consignacaoService,
                mock(PedidoService.class), mock(Validator.class), conferencia, consignacaoRepository, mock(PedidoRepository.class),
                itemRepo, preAcertoRepo);
    }

    Pedido novoPedido(long id) {
        Pedido p = new Pedido();
        p.setId(id);
        p.setStatus(StatusPedido.SEPARADO);
        p.setTipo(TipoItem.PRODUTO);
        p.setProdutos(new ArrayList<>());
        return p;
    }

    PedidoProduto item(Pedido p, long id, Produto prod, int qtd) {
        PedidoProduto i = new PedidoProduto();
        i.setId(id);
        i.setProduto(prod);
        i.setQuantidade(qtd);
        i.setQuantidadeCancelada(0);
        p.adicionarProduto(i);
        return i;
    }

    ConsignacaoProduto linha(Produto prod, int qtd) {
        ConsignacaoProduto cp = new ConsignacaoProduto();
        cp.setProduto(prod);
        cp.setQuantidade(qtd);
        consignacao.adicionarProduto(cp);
        return cp;
    }

    // registro de inclusão do item (produto gravado = o do item no momento)
    MontagemItemIncluido registro(PedidoProduto it, int qtd, Produto gravado) {
        MontagemItemIncluido r = new MontagemItemIncluido();
        r.setId(seq++);
        r.setMontagemId(1L);
        r.setConsignacaoId(9L);
        r.setPedidoProdutoId(it.getId());
        r.setQuantidade(qtd);
        r.setProdutoId(gravado != null ? gravado.getId() : null);
        r.setCreatedAt(LocalDateTime.now().plusSeconds(seq));
        banco.add(r);
        return r;
    }

    int qtdNaConsignacao(Produto p) {
        return consignacao.getProdutos().stream().filter(l -> l.getProduto().getId().equals(p.getId())).mapToInt(ConsignacaoProduto::getQuantidade).sum();
    }

    MontagemConferencia conf() { return new MontagemConferencia(itemRepo); }

    @Test
    void semAlteracaoNaoHaSobraNemPedidoAlterado() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        var c = conf().calcular(montagem);
        assertThat(c.sobras()).isEmpty();
        assertThat(c.pedidosAlterados()).isEmpty();
        assertThat(c.ok()).isTrue();
        assertThat(service.previaCorrigirProdutos(1L, null, null).podeCorrigir()).isFalse(); // nada a corrigir
    }

    @Test
    void quantidadeReduzidaViraSobraEBloqueiaAConclusao() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        it.setQuantidadeCancelada(1);
        var c = conf().calcular(montagem);
        assertThat(c.sobras()).hasSize(1);
        assertThat(c.sobras().get(0).quantidade()).isEqualTo(1);
        assertThat(c.pedidosAlterados()).containsExactly(5L);
        assertThat(c.ok()).isFalse();
        assertThatThrownBy(() -> new MontagemValidation().validarConferencia(c)).isInstanceOf(ItemInvalidoException.class)
                .hasMessageContaining("produtos do(s) pedido(s) 5 foram alterados após a inclusão; corrija na conferência");
    }

    @Test
    void corrigirReduzidaRetiraASobraEAcertaORegistro() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 7); // 3 manuais + 4 do pedido
        MontagemItemIncluido r = registro(it, 4, a);
        it.setQuantidadeCancelada(1);
        var res = service.corrigirProdutos(1L, null, null);
        assertThat(qtdNaConsignacao(a)).isEqualTo(6);
        assertThat(res.retirados()).hasSize(1);
        assertThat(r.getQuantidade()).isEqualTo(3);
        assertThat(res.conferencia().sobras()).isEmpty();
        assertThat(res.conferencia().ok()).isTrue();
    }

    @Test
    void trocaDeVinculoRetiraOAntigoESomaONovo() {
        PedidoProduto it = item(pedido, 1, a, 2);
        linha(a, 2);
        MontagemItemIncluido r = registro(it, 2, a);
        it.setProduto(b);
        var prev = service.previaCorrigirProdutos(1L, null, null);
        assertThat(prev.podeCorrigir()).isTrue();
        assertThat(prev.totalUnidadesRetirar()).isEqualTo(2);
        assertThat(prev.totalUnidadesAdicionar()).isEqualTo(2);
        assertThat(qtdNaConsignacao(a)).isEqualTo(2); // prévia não altera
        var res = service.corrigirProdutos(1L, null, null);
        assertThat(qtdNaConsignacao(a)).isZero();
        assertThat(qtdNaConsignacao(b)).isEqualTo(2);
        assertThat(banco).hasSize(1);
        assertThat(r.getProdutoId()).isEqualTo(b.getId());
        assertThat(res.conferencia().ok()).isTrue();
    }

    @Test
    void quantidadeAumentadaSomaOPendenteNaConsignacaoDoRegistro() {
        PedidoProduto it = item(pedido, 1, a, 3);
        linha(a, 3);
        MontagemItemIncluido r = registro(it, 3, a);
        it.setQuantidade(5);
        assertThat(conf().calcular(montagem).pedidosAlterados()).containsExactly(5L);
        var res = service.corrigirProdutos(1L, null, null);
        assertThat(qtdNaConsignacao(a)).isEqualTo(5);
        assertThat(r.getQuantidade()).isEqualTo(5);
        assertThat(res.retirados()).isEmpty();
        assertThat(res.adicionados()).hasSize(1);
        assertThat(res.conferencia().ok()).isTrue();
    }

    @Test
    void itemTotalmenteCanceladoRetiraTudoEApagaORegistro() {
        PedidoProduto it = item(pedido, 1, a, 2);
        linha(a, 2);
        registro(it, 2, a);
        it.setQuantidadeCancelada(2);
        service.corrigirProdutos(1L, null, null);
        assertThat(consignacao.getProdutos()).isEmpty();
        assertThat(banco).isEmpty();
    }

    @Test
    void consignacaoConfirmadaEPreAcertoBloqueiamSemAlterarNada() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        it.setQuantidadeCancelada(1);
        consignacao.setConfirmada(true);
        assertThatThrownBy(() -> service.corrigirProdutos(1L, null, null)).isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A consignação 9 está confirmada e não pode ser alterada.");
        assertThat(qtdNaConsignacao(a)).isEqualTo(4);
        consignacao.setConfirmada(false);
        PreAcertoConsignacao pa = new PreAcertoConsignacao();
        pa.setConsignacao(consignacao);
        when(preAcertoRepo.findNaoCanceladosDasConsignacoes(anyCollection())).thenReturn(List.of(pa));
        assertThat(service.previaCorrigirProdutos(1L, null, null).bloqueios())
                .containsExactly("A consignação 9 possui pré-acerto e não pode ser alterada.");
    }

    @Test
    void pedidoEmRevisaoBloqueiaACorrecao() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        it.setQuantidadeCancelada(1);
        pedido.setStatus(StatusPedido.REVISAO);
        assertThat(service.previaCorrigirProdutos(1L, null, null).bloqueios())
                .containsExactly("O pedido 5 está em revisão; conclua a revisão antes de corrigir os produtos.");
        assertThat(conf().calcular(montagem).pedidosNaoSeparados()).hasSize(1); // e já bloqueia concluir
    }

    @Test
    void filtroPorPedidoCorrigeSoEsse() {
        PedidoProduto i1 = item(pedido, 1, a, 4);
        PedidoProduto i2 = item(outroPedido, 2, b, 4);
        linha(a, 4);
        linha(b, 4);
        registro(i1, 4, a);
        registro(i2, 4, b);
        i1.setQuantidadeCancelada(1);
        i2.setQuantidadeCancelada(1);
        service.corrigirProdutos(1L, 5L, null);
        assertThat(qtdNaConsignacao(a)).isEqualTo(3);
        assertThat(qtdNaConsignacao(b)).isEqualTo(4);
        assertThatThrownBy(() -> service.corrigirProdutos(1L, 99L, null)).isInstanceOf(ObjetoNaoEncontradoException.class);
    }

    @Test
    void itemNovoDePedidoJaIncluidoSemDestinoUnicoExigeConsignacao() {
        Consignacao outra = new Consignacao();
        outra.setId(10L);
        outra.setCancelada(false);
        outra.setTipo(TipoItem.PRODUTO);
        outra.setConfirmada(false);
        outra.setProdutos(new ArrayList<>());
        montagem.getConsignacoes().add(outra);
        PedidoProduto i1 = item(pedido, 1, a, 2);
        linha(a, 2);
        registro(i1, 2, a);
        item(pedido, 2, b, 3).setSeparado(true); // item novo, sem registro
        assertThat(service.previaCorrigirProdutos(1L, null, null).bloqueios())
                .containsExactly("Informe a consignação de destino dos produtos do pedido 5.");
        when(consignacaoRepository.findById(10L)).thenReturn(Optional.of(outra));
        var prev = service.previaCorrigirProdutos(1L, null, 9L);
        assertThat(prev.podeCorrigir()).isTrue();
        service.corrigirProdutos(1L, null, 9L);
        assertThat(qtdNaConsignacao(b)).isEqualTo(3);
    }

    @Test
    void legadoNaoGeraSobra() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, null);
        it.setQuantidadeCancelada(2);
        assertThat(conf().calcular(montagem).sobras()).isEmpty();
    }

    @Test
    void montagemConcluidaNaoGeraSobraEBloqueia() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        it.setQuantidadeCancelada(1);
        montagem.setStatus(StatusMontagem.CONCLUIDA);
        assertThat(conf().calcular(montagem).sobras()).isEmpty();
        assertThatThrownBy(() -> service.corrigirProdutos(1L, null, null)).isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void sobraNuncaAlemDoQueAConsignacaoTem() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 1); // usuário já tinha reduzido à mão
        MontagemItemIncluido r = registro(it, 4, a);
        it.setQuantidadeCancelada(2);
        var res = service.corrigirProdutos(1L, null, null);
        assertThat(res.retirados()).isEmpty(); // a consignação já tem menos do que o pedido justifica: só falta somar
        assertThat(qtdNaConsignacao(a)).isEqualTo(2);
        assertThat(r.getQuantidade()).isEqualTo(2);
    }
}
