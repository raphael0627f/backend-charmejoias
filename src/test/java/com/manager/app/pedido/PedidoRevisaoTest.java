package com.manager.app.pedido;

import com.manager.app.montagem.MontagemMostruario;
import com.manager.app.montagem.MontagemMostruarioRepository;
import com.manager.app.montagem.StatusMontagem;
import com.manager.app.pedido.dto.PedidoProdutoRequestDTO;
import com.manager.app.pedido.dto.PedidoStatusRequestDTO;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.shared.TipoItem;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

// status REVISAO: alternador dentro de SEPARADO
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PedidoRevisaoTest {

    @Mock PedidoRepository repository;
    @Mock MontagemMostruarioRepository montagemRepository;
    @Mock ProdutoService produtoService;
    @Spy PedidoValidation validation = new PedidoValidation();
    @InjectMocks PedidoService service;

    Pedido pedido;
    PedidoProduto item;
    Produto produto = new Produto();

    @BeforeEach
    void setUp() {
        produto.setId(UUID.randomUUID());
        pedido = new Pedido();
        pedido.setId(1L);
        pedido.setStatus(StatusPedido.SEPARADO);
        pedido.setTipo(TipoItem.PRODUTO);
        pedido.setProdutos(new ArrayList<>());
        item = new PedidoProduto();
        item.setId(10L);
        item.setProduto(produto);
        item.setQuantidade(5);
        item.setQuantidadeCancelada(0);
        item.setSeparado(true);
        item.setPreco(BigDecimal.TEN);
        pedido.adicionarProduto(item);
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(montagemRepository.findByPedidos_Id(anyLong())).thenReturn(Optional.empty());
        when(produtoService.findByIdAndAtivo(produto.getId())).thenReturn(produto);
    }

    PedidoStatusRequestDTO para(StatusPedido s) {
        PedidoStatusRequestDTO r = new PedidoStatusRequestDTO();
        r.setId(1L);
        r.setStatus(s);
        return r;
    }

    @Test
    void separadoEntraEmRevisao() {
        assertThat(service.updateStatus(para(StatusPedido.REVISAO)).getStatus()).isEqualTo(StatusPedido.REVISAO);
    }

    @Test
    void soEntraEmRevisaoAPartirDeSeparado() {
        for (StatusPedido s : new StatusPedido[]{StatusPedido.PRODUCAO, StatusPedido.PENDENTE, StatusPedido.SEPARACAO, StatusPedido.ENVIADO, StatusPedido.CANCELADO}) {
            pedido.setStatus(s);
            assertThatThrownBy(() -> service.updateStatus(para(StatusPedido.REVISAO))).isInstanceOf(ItemInvalidoException.class);
        }
    }

    @Test
    void pedidoDeMontagemConcluidaOuCanceladaNaoEntraEmRevisao() {
        for (StatusMontagem sm : new StatusMontagem[]{StatusMontagem.CONCLUIDA, StatusMontagem.CANCELADA}) {
            MontagemMostruario m = new MontagemMostruario();
            m.setId(3L);
            m.setStatus(sm);
            when(montagemRepository.findByPedidos_Id(1L)).thenReturn(Optional.of(m));
            assertThatThrownBy(() -> service.updateStatus(para(StatusPedido.REVISAO))).isInstanceOf(ItemInvalidoException.class)
                    .hasMessageContaining("não pode entrar em revisão");
        }
        MontagemMostruario aberta = new MontagemMostruario();
        aberta.setId(3L);
        aberta.setStatus(StatusMontagem.EM_MONTAGEM);
        when(montagemRepository.findByPedidos_Id(1L)).thenReturn(Optional.of(aberta));
        assertThat(service.updateStatus(para(StatusPedido.REVISAO)).getStatus()).isEqualTo(StatusPedido.REVISAO);
    }

    @Test
    void revisaoSoSaiParaSeparadoComTudoSeparado() {
        pedido.setStatus(StatusPedido.REVISAO);
        item.setSeparado(false);
        assertThatThrownBy(() -> service.updateStatus(para(StatusPedido.SEPARADO))).isInstanceOf(ItemInvalidoException.class)
                .hasMessage("O pedido 1 ainda tem itens não separados.");
        assertThat(pedido.getStatus()).isEqualTo(StatusPedido.REVISAO);
        item.setSeparado(true);
        assertThat(service.updateStatus(para(StatusPedido.SEPARADO)).getStatus()).isEqualTo(StatusPedido.SEPARADO);
    }

    @Test
    void revisaoNaoVaiParaEnviadoNemCancelado() {
        pedido.setStatus(StatusPedido.REVISAO);
        assertThatThrownBy(() -> service.updateStatus(para(StatusPedido.ENVIADO))).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> service.cancelar(1L, "motivo valido")).isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void marcarSeparadoEVincularLiberadosEmRevisao() {
        pedido.setStatus(StatusPedido.REVISAO);
        item.setSeparado(false);
        assertThat(service.marcarItemSeparado(1L, 10L, true).getProdutos().get(0).isSeparado()).isTrue();
        pedido.setStatus(StatusPedido.SEPARADO);
        assertThatThrownBy(() -> service.marcarItemSeparado(1L, 10L, false)).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> new PedidoValidation().validarVinculoProduto(pedido, item)).isInstanceOf(ItemInvalidoException.class);
        pedido.setStatus(StatusPedido.REVISAO);
        item.setAceitaTrocaVinculo(true);
        new PedidoValidation().validarVinculoProduto(pedido, item);
    }

    @Test
    void cancelarItemPermitidoEmRevisao() {
        pedido.setStatus(StatusPedido.REVISAO);
        service.cancelarItem(1L, 10L, 2, "motivo valido");
        assertThat(item.getQuantidadeCancelada()).isEqualTo(2);
        assertThat(pedido.getStatus()).isEqualTo(StatusPedido.REVISAO);
    }

    @Test
    void emRevisaoNaoCancelaOUltimoItemDisponivelMasOutrosStatusSim() {
        pedido.setStatus(StatusPedido.REVISAO);
        assertThatThrownBy(() -> service.cancelarItem(1L, 10L, 5, "motivo valido")).isInstanceOf(ItemInvalidoException.class)
                .hasMessage("Não é possível cancelar o último item de um pedido em revisão. Conclua a revisão e cancele o pedido.");
        assertThat(item.getQuantidadeCancelada()).isZero();
        assertThat(pedido.getStatus()).isEqualTo(StatusPedido.REVISAO);
        service.cancelarItem(1L, 10L, 4, "motivo valido"); // sobra 1: permitido
        assertThat(item.getQuantidadeCancelada()).isEqualTo(4);
        assertThatThrownBy(() -> service.cancelarItem(1L, 10L, 1, "motivo valido")).isInstanceOf(ItemInvalidoException.class);
        pedido.setStatus(StatusPedido.SEPARADO);
        service.cancelarItem(1L, 10L, 1, "motivo valido");
        assertThat(pedido.getStatus()).isEqualTo(StatusPedido.CANCELADO);
    }

    @Test
    void emRevisaoComOutroItemDisponivelPodeCancelarUmItemInteiro() {
        pedido.setStatus(StatusPedido.REVISAO);
        PedidoProduto outro = new PedidoProduto();
        outro.setId(11L);
        outro.setProduto(produto);
        outro.setQuantidade(1);
        outro.setQuantidadeCancelada(0);
        pedido.adicionarProduto(outro);
        service.cancelarItem(1L, 10L, 5, "motivo valido");
        assertThat(pedido.getStatus()).isEqualTo(StatusPedido.REVISAO);
    }

    PedidoProdutoRequestDTO novoItem(int qtd) {
        PedidoProdutoRequestDTO r = new PedidoProdutoRequestDTO();
        r.setProdutoId(produto.getId());
        r.setQuantidade(qtd);
        r.setPreco(BigDecimal.ONE);
        return r;
    }

    @Test
    void incluirItensSoEmRevisaoEEntraNaoSeparado() {
        assertThatThrownBy(() -> service.incluirItens(1L, List.of(novoItem(1)))).isInstanceOf(ItemInvalidoException.class);
        pedido.setStatus(StatusPedido.REVISAO);
        service.incluirItens(1L, List.of(novoItem(2)));
        assertThat(pedido.getProdutos()).hasSize(2); // preço diferente: item novo, o existente não é tocado
        assertThat(pedido.getProdutos().get(1).isSeparado()).isFalse();
        assertThat(item.isSeparado()).isTrue();
        assertThat(item.getQuantidade()).isEqualTo(5);
    }

    @Test
    void incluirItemIgualSomaAQuantidadeEDesmarcaSeparado() {
        pedido.setStatus(StatusPedido.REVISAO);
        PedidoProdutoRequestDTO r = novoItem(2);
        r.setPreco(BigDecimal.TEN);
        service.incluirItens(1L, List.of(r));
        assertThat(pedido.getProdutos()).hasSize(1);
        assertThat(item.getQuantidade()).isEqualTo(7);
        assertThat(item.isSeparado()).isFalse();
    }

    @Test
    void aumentarQuantidadeDesmarcaSeparadoEPrecoNaoMuda() {
        pedido.setStatus(StatusPedido.REVISAO);
        service.alterarQuantidadeItem(1L, 10L, 8, null);
        assertThat(item.getQuantidade()).isEqualTo(8);
        assertThat(item.getQuantidadeCancelada()).isZero();
        assertThat(item.isSeparado()).isFalse();
        assertThat(item.getPreco()).isEqualByComparingTo("10");
    }

    @Test
    void reduzirExigeMotivoEViraCancelamentoParcial() {
        pedido.setStatus(StatusPedido.REVISAO);
        assertThatThrownBy(() -> service.alterarQuantidadeItem(1L, 10L, 3, null)).isInstanceOf(ItemInvalidoException.class);
        service.alterarQuantidadeItem(1L, 10L, 3, "motivo valido");
        assertThat(item.getQuantidade()).isEqualTo(5);
        assertThat(item.getQuantidadeCancelada()).isEqualTo(2);
        assertThat(item.getMotivoCancelamento()).isEqualTo("motivo valido");
        assertThat(item.isSeparado()).isFalse();
    }

    @Test
    void quantidadeZeroOuForaDeRevisaoRecusada() {
        assertThatThrownBy(() -> service.alterarQuantidadeItem(1L, 10L, 3, "motivo valido")).isInstanceOf(ItemInvalidoException.class);
        pedido.setStatus(StatusPedido.REVISAO);
        assertThatThrownBy(() -> service.alterarQuantidadeItem(1L, 10L, 0, "motivo valido")).isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void mesmaQuantidadeNaoMudaNada() {
        pedido.setStatus(StatusPedido.REVISAO);
        service.alterarQuantidadeItem(1L, 10L, 5, null);
        assertThat(item.isSeparado()).isTrue();
    }
}
