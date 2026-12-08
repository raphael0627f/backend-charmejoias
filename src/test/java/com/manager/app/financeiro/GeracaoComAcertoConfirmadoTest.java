package com.manager.app.financeiro;

import com.manager.app.acertoconsignacao.AcertoConsignacao;
import com.manager.app.acertoconsignacao.AcertoConsignacaoRepository;
import com.manager.app.cliente.Cliente;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoRepository;
import com.manager.app.preacerto.PreAcertoConsignacao;
import com.manager.app.preacerto.PreAcertoConsignacaoProdutoRepository;
import com.manager.app.preacerto.PreAcertoConsignacaoRepository;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// com o acerto confirmado o pré-acerto não gera título novo; o saldo (inclusive o de título do pré-acerto cancelado) é titulado pelo acerto
class GeracaoComAcertoConfirmadoTest {

    private final PreAcertoConsignacaoRepository preAcertos = mock(PreAcertoConsignacaoRepository.class);
    private final PreAcertoConsignacaoProdutoRepository produtos = mock(PreAcertoConsignacaoProdutoRepository.class);
    private final AcertoConsignacaoRepository acertos = mock(AcertoConsignacaoRepository.class);
    private final ConsignacaoRepository consignacoes = mock(ConsignacaoRepository.class);
    private final ContaReceberRepository titulos = mock(ContaReceberRepository.class);
    private final ContaReceberService contaReceberService = mock(ContaReceberService.class);
    private final DocumentoFinanceiroService service = new DocumentoFinanceiroService(mock(ExcedenteAcertoService.class),
            mock(AjustePreAcertoService.class), preAcertos, produtos, acertos, consignacoes, titulos, mock(CategoriaReceitaRepository.class),
            contaReceberService, mock(ContaReceberRecebimentoService.class), mock(ContaReceberMapper.class),
            mock(com.manager.app.infinitepay.ContaReceberLinkPagamentoRepository.class), mock(ContaReceberRecebimentoRepository.class),
            new DocumentoValoresService(preAcertos, produtos, acertos));

    @BeforeEach
    void cenario() {
        Cliente cliente = new Cliente();
        cliente.setAtivo(true);
        Consignacao consignacao = new Consignacao();
        consignacao.setId(1L);
        consignacao.setCliente(cliente);
        ConsignacaoProduto item = new ConsignacaoProduto();
        item.setPreco(new BigDecimal("80"));
        item.setQuantidade(1);
        consignacao.getProdutos().add(item);

        PreAcertoConsignacao preAcerto = new PreAcertoConsignacao();
        preAcerto.setId(10L);
        preAcerto.setConsignacao(consignacao);
        preAcerto.setCliente(cliente);
        AcertoConsignacao acerto = new AcertoConsignacao();
        acerto.setId(20L);
        acerto.setConsignacao(consignacao);
        acerto.setConfirmado(true);

        // título do pré-acerto cancelado depois do acerto: aparece no histórico, mas não é ativo
        ContaReceber cancelado = new ContaReceber();
        cancelado.setId(5L);
        cancelado.setPreAcerto(preAcerto);
        cancelado.setValor(new BigDecimal("100"));
        cancelado.setValorRecebido(BigDecimal.ZERO);
        cancelado.setSituacao(SituacaoContaReceber.CANCELADO);

        when(preAcertos.findById(10L)).thenReturn(Optional.of(preAcerto));
        when(preAcertos.findByIdForUpdate(10L)).thenReturn(Optional.of(preAcerto));
        when(preAcertos.consignacaoIdDe(10L)).thenReturn(List.of(1L));
        when(consignacoes.findByIdForUpdate(1L)).thenReturn(Optional.of(consignacao));
        when(acertos.findById(20L)).thenReturn(Optional.of(acerto));
        when(titulos.findTodosDaConsignacao(1L)).thenReturn(List.of(cancelado));
        when(titulos.findByPreAcertoIdOrderByIdAsc(10L)).thenReturn(List.of(cancelado));
    }

    @Test
    void preAcertoNaoGeraEOAcertoPodeTitularOSaldo() {
        when(acertos.findConsignacaoIdsComAcertoConfirmado(any())).thenReturn(List.of(1L));

        var preAcerto = service.resumoPreAcerto(10L);
        assertThat(preAcerto.podeGerar()).isFalse();
        assertThat(preAcerto.motivoBloqueio()).isEqualTo("O acerto já foi confirmado. Gere o título pelo acerto.");
        assertThatThrownBy(() -> service.gerarDoPreAcerto(10L, null)).isInstanceOf(ItemInvalidoException.class)
                .hasMessage("O acerto já foi confirmado. Gere o título pelo acerto.");
        verifyNoInteractions(contaReceberService);

        var acerto = service.resumoAcerto(20L);
        assertThat(acerto.podeGerar()).isTrue();
        assertThat(acerto.saldoATitular()).isEqualByComparingTo("80");
    }

    @Test
    void semAcertoConfirmadoOPreAcertoSegueGerando() {
        when(acertos.findConsignacaoIdsComAcertoConfirmado(any())).thenReturn(List.of());
        assertThat(service.resumoPreAcerto(10L).motivoBloqueio()).isNotEqualTo("O acerto já foi confirmado. Gere o título pelo acerto.");
    }
}
