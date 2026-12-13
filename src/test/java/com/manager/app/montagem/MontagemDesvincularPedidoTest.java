package com.manager.app.montagem;

import com.manager.app.cliente.Cliente;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoItemAdicionar;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoRepository;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.montagem.dto.MontagemDesvinculoDTOs;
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

// desvincular pedido da montagem: retira da consignação só o que o pedido incluiu (registrado), tudo ou nada
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MontagemDesvincularPedidoTest {

    @Mock ConsignacaoRepository consignacaoRepository;
    @Mock MontagemMostruarioRepository repository;
    @Mock MontagemItemIncluidoRepository itemRepo;
    @Mock PreAcertoConsignacaoRepository preAcertoRepo;
    @Mock UsuarioAuditorAware auditor;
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
        consignacao.setProdutos(new ArrayList<>());
        montagem.setConsignacoes(new ArrayList<>(List.of(consignacao)));
        when(repository.findById(1L)).thenReturn(Optional.of(montagem));
        when(consignacaoRepository.findById(9L)).thenReturn(Optional.of(consignacao));
        when(consignacaoRepository.findByIdForUpdate(anyLong())).thenReturn(Optional.of(consignacao));
        when(itemRepo.findByMontagemId(1L)).thenAnswer(i -> new ArrayList<>(banco));
        when(preAcertoRepo.findNaoCanceladosDasConsignacoes(anyCollection())).thenReturn(List.of());
        when(auditor.getCurrentAuditor()).thenReturn(Optional.empty());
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

    @Test
    void casoNormalRetiraSoOQueOPedidoIncluiuEPreservaOAdicionadoAMao() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 7); // 3 da consignação + 4 do pedido
        registro(it, 4, a);
        var r = service.desvincularPedido(1L, 5L);
        assertThat(qtdNaConsignacao(a)).isEqualTo(3);
        assertThat(r.retirados()).hasSize(1);
        assertThat(r.retirados().get(0).quantidade()).isEqualTo(4);
        assertThat(r.naoRetirados()).isEmpty();
        assertThat(banco).isEmpty();
        assertThat(montagem.getPedidos()).extracting(Pedido::getId).containsExactly(6L);
    }

    @Test
    void consignacaoReduzidaARetiradaEOMinimo() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 2); // usuário reduziu de 7 para 2
        registro(it, 4, a);
        var r = service.desvincularPedido(1L, 5L);
        assertThat(r.retirados().get(0).quantidade()).isEqualTo(2);
        assertThat(consignacao.getProdutos()).isEmpty(); // linha zerada é removida
    }

    @Test
    void produtoRemovidoDaConsignacaoNaoRetiraNadaEApagaOsRegistros() {
        PedidoProduto it = item(pedido, 1, a, 4);
        registro(it, 4, a);
        var r = service.desvincularPedido(1L, 5L);
        assertThat(r.retirados()).isEmpty();
        assertThat(banco).isEmpty();
        assertThat(montagem.getPedidos()).hasSize(1);
    }

    @Test
    void linhaQueZeraERemovidaEAsOutrasPermanecem() {
        PedidoProduto it = item(pedido, 1, a, 3);
        linha(a, 3);
        linha(b, 5);
        registro(it, 3, a);
        service.desvincularPedido(1L, 5L);
        assertThat(consignacao.getProdutos()).hasSize(1);
        assertThat(qtdNaConsignacao(b)).isEqualTo(5);
    }

    @Test
    void variosPedidosSomadosCadaUmRetiraASuaParte() {
        PedidoProduto i1 = item(pedido, 1, a, 4);
        PedidoProduto i2 = item(outroPedido, 2, a, 2);
        linha(a, 6);
        registro(i1, 4, a);
        registro(i2, 2, a);
        service.desvincularPedido(1L, 5L);
        assertThat(qtdNaConsignacao(a)).isEqualTo(2);
        assertThat(banco).hasSize(1);
        assertThat(banco.get(0).getPedidoProdutoId()).isEqualTo(2L);
    }

    @Test
    void itemQueTrocouDeProdutoRetiraOProdutoGravadoNaInclusao() {
        PedidoProduto it = item(pedido, 1, a, 2);
        linha(a, 2);
        registro(it, 2, a);
        it.setProduto(b); // troca de vínculo depois da inclusão
        var r = service.desvincularPedido(1L, 5L);
        assertThat(r.retirados().get(0).produtoId()).isEqualTo(a.getId());
        assertThat(consignacao.getProdutos()).isEmpty();
    }

    @Test
    void registroLegadoNaoERetiradoEApareceEmNaoRetirados() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, null);
        var r = service.desvincularPedido(1L, 5L);
        assertThat(r.retirados()).isEmpty();
        assertThat(r.naoRetirados()).hasSize(1);
        assertThat(r.naoRetirados().get(0).quantidade()).isEqualTo(4);
        assertThat(qtdNaConsignacao(a)).isEqualTo(4);
        assertThat(banco).isEmpty();
    }

    @Test
    void consignacaoConfirmadaBloqueiaETudoPermanece() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        consignacao.setConfirmada(true);
        assertThatThrownBy(() -> service.desvincularPedido(1L, 5L)).isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A consignação 9 está confirmada e não pode ter produtos retirados.");
        assertThat(qtdNaConsignacao(a)).isEqualTo(4);
        assertThat(banco).hasSize(1);
        assertThat(montagem.getPedidos()).hasSize(2);
        verify(itemRepo, never()).deleteAll(anyCollection());
    }

    @Test
    void consignacaoCanceladaNaoTemOQueRetirarEDesvincula() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        consignacao.setCancelada(true);
        // cancelada não conta como conteúdo existente: nada a retirar, desvincula normalmente
        var r = service.desvincularPedido(1L, 5L);
        assertThat(r.retirados()).isEmpty();
        assertThat(qtdNaConsignacao(a)).isEqualTo(4);
    }

    @Test
    void preAcertoAtivoBloqueia() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        PreAcertoConsignacao pa = new PreAcertoConsignacao();
        pa.setConsignacao(consignacao);
        when(preAcertoRepo.findNaoCanceladosDasConsignacoes(anyCollection())).thenReturn(List.of(pa));
        assertThatThrownBy(() -> service.desvincularPedido(1L, 5L)).isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A consignação 9 possui pré-acerto e não pode ter produtos retirados.");
        assertThat(qtdNaConsignacao(a)).isEqualTo(4);
        assertThat(montagem.getPedidos()).hasSize(2);
    }

    @Test
    void montagemConcluidaBloqueia() {
        item(pedido, 1, a, 1);
        montagem.setStatus(StatusMontagem.CONCLUIDA);
        assertThatThrownBy(() -> service.desvincularPedido(1L, 5L)).isInstanceOf(ItemInvalidoException.class);
        assertThat(montagem.getPedidos()).hasSize(2);
    }

    @Test
    void pedidoNaoVinculadoNaoEncontrado() {
        assertThatThrownBy(() -> service.desvincularPedido(1L, 99L)).isInstanceOf(ObjetoNaoEncontradoException.class);
    }

    @Test
    void previaNaoAlteraNadaEResumeOQueSeraRetirado() {
        PedidoProduto i1 = item(pedido, 1, a, 4);
        PedidoProduto i2 = item(pedido, 2, b, 1);
        linha(a, 6);
        linha(b, 1);
        registro(i1, 4, a);
        registro(i2, 1, b);
        MontagemDesvinculoDTOs.Previa p = service.previaDesvincularPedido(1L, 5L);
        assertThat(p.podeDesvincular()).isTrue();
        assertThat(p.totalUnidades()).isEqualTo(5);
        assertThat(p.totalProdutos()).isEqualTo(2);
        assertThat(p.consignacaoIds()).containsExactly(9L);
        assertThat(qtdNaConsignacao(a)).isEqualTo(6);
        assertThat(banco).hasSize(2);
        assertThat(montagem.getPedidos()).hasSize(2);
    }

    @Test
    void previaInformaBloqueios() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        consignacao.setConfirmada(true);
        var p = service.previaDesvincularPedido(1L, 5L);
        assertThat(p.podeDesvincular()).isFalse();
        assertThat(p.bloqueios()).containsExactly("A consignação 9 está confirmada e não pode ter produtos retirados.");
    }

    @Test
    void desvincularERevincularDeixaOPedidoTodoPendente() {
        PedidoProduto it = item(pedido, 1, a, 4);
        linha(a, 4);
        registro(it, 4, a);
        service.desvincularPedido(1L, 5L);
        assertThat(qtdNaConsignacao(a)).isZero();
        assertThat(new MontagemConferencia(itemRepo).registrosValidos(montagem, true)).isEmpty();
    }

    @Test
    void retirarProdutosDaConsignacaoNuncaFicaNegativo() {
        linha(a, 2);
        consignacaoService.retirarProdutos(9L, List.of(new ConsignacaoItemAdicionar(a.getId(), null, 5)));
        assertThat(consignacao.getProdutos()).isEmpty();
    }
}
