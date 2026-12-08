package com.manager.app.financeiro;

import com.manager.app.consignacao.Consignacao;
import com.manager.app.financeiro.dto.SituacaoFinanceiraConsignacaoDTOs;
import com.manager.app.preacerto.PreAcertoConsignacao;
import com.manager.app.preacerto.PreAcertoConsignacaoProdutoRepository;
import com.manager.app.preacerto.PreAcertoConsignacaoRepository;
import com.manager.app.preacerto.PreAcertoConsignacaoTotaisProjecao;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// situação financeira em lote: sem pré-acerto, sem título, parcial, quitado, ordem do pedido e quantidade fixa de consultas
class SituacaoFinanceiraConsignacaoServiceTest {

    private final PreAcertoConsignacaoRepository preAcertos = mock(PreAcertoConsignacaoRepository.class);
    private final PreAcertoConsignacaoProdutoRepository produtos = mock(PreAcertoConsignacaoProdutoRepository.class);
    private final ContaReceberRepository titulos = mock(ContaReceberRepository.class);
    private final SituacaoFinanceiraConsignacaoService service = new SituacaoFinanceiraConsignacaoService(preAcertos, produtos, titulos);

    private static PreAcertoConsignacao preAcerto(long id, long consignacaoId, String desconto) {
        PreAcertoConsignacao p = new PreAcertoConsignacao();
        p.setId(id);
        Consignacao c = new Consignacao();
        c.setId(consignacaoId);
        p.setConsignacao(c);
        p.setDesconto(new BigDecimal(desconto));
        return p;
    }

    private static PreAcertoConsignacaoTotaisProjecao total(long id, String valor) {
        PreAcertoConsignacaoTotaisProjecao t = mock(PreAcertoConsignacaoTotaisProjecao.class);
        when(t.getPreAcertoId()).thenReturn(id);
        when(t.getValorTotal()).thenReturn(new BigDecimal(valor));
        return t;
    }

    private static ContaReceber titulo(PreAcertoConsignacao p, String valor, String recebido, SituacaoContaReceber situacao) {
        ContaReceber c = new ContaReceber();
        c.setPreAcerto(p);
        c.setValor(new BigDecimal(valor));
        c.setValorRecebido(new BigDecimal(recebido));
        c.setSituacao(situacao);
        return c;
    }

    @Test
    void calculaPorConsignacaoNaOrdemPedidaComTresConsultas() {
        PreAcertoConsignacao semTitulo = preAcerto(11, 1, "10");
        PreAcertoConsignacao parcial = preAcerto(12, 2, "0");
        PreAcertoConsignacao quitado = preAcerto(13, 3, "0");
        when(preAcertos.findNaoCanceladosDasConsignacoes(any())).thenReturn(List.of(semTitulo, parcial, quitado));
        var totais = List.of(total(11, "100"), total(12, "200"), total(13, "50"));
        when(produtos.buscarTotais(any())).thenReturn(totais);
        when(titulos.findAtivosDosPreAcertos(any())).thenReturn(List.of(
                titulo(parcial, "120", "20", SituacaoContaReceber.RECEBIDO_PARCIAL),
                titulo(parcial, "80", "0", SituacaoContaReceber.ABERTO),
                titulo(quitado, "50", "50", SituacaoContaReceber.RECEBIDO)));

        var r = service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(List.of(3L, 9L, 1L, 2L, 3L)));

        assertThat(r).extracting(SituacaoFinanceiraConsignacaoDTOs.Item::consignacaoId).containsExactly(3L, 9L, 1L, 2L);
        assertThat(r).extracting(SituacaoFinanceiraConsignacaoDTOs.Item::preAcertoId).containsExactly(13L, null, 11L, 12L);
        assertThat(r).extracting(i -> i.valorPreAcerto().toPlainString()).containsExactly("50.00", "0.00", "90.00", "200.00");
        assertThat(r).extracting(SituacaoFinanceiraConsignacaoDTOs.Item::possuiTitulo).containsExactly(true, false, false, true);
        assertThat(r).extracting(i -> i.valorAbatido().toPlainString()).containsExactly("50.00", "0.00", "0.00", "20.00");
        assertThat(r).extracting(i -> i.saldoEmAberto().toPlainString()).containsExactly("0.00", "0.00", "0.00", "180.00");
        verify(preAcertos).findNaoCanceladosDasConsignacoes(any());
        verify(produtos).buscarTotais(any());
        verify(titulos).findAtivosDosPreAcertos(any());
        verifyNoMoreInteractions(preAcertos, produtos, titulos);
    }

    @Test
    void listaVaziaNaoConsultaEEntradasInvalidasSaoRecusadas() {
        assertThat(service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(List.of()))).isEmpty();
        assertThatThrownBy(() -> service.consultar(null)).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(Arrays.asList(1L, null))))
                .isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(LongStream.rangeClosed(1, 501).boxed().toList())))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("500");
        verifyNoInteractions(preAcertos, produtos, titulos);
    }

    @Test
    void exigeAMesmaPermissaoDoResumoFinanceiro() throws Exception {
        var rota = TituloConsignacaoController.class.getMethod("situacaoFinanceira", SituacaoFinanceiraConsignacaoDTOs.Request.class);
        var resumo = TituloConsignacaoController.class.getMethod("resumoPreAcerto", Long.class);
        assertThat(rota.getAnnotation(PreAuthorize.class).value()).isEqualTo(resumo.getAnnotation(PreAuthorize.class).value());
    }
}
