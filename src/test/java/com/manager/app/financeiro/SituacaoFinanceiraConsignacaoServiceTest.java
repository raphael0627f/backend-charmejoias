package com.manager.app.financeiro;

import com.manager.app.acertoconsignacao.AcertoConsignacao;
import com.manager.app.acertoconsignacao.AcertoConsignacaoRepository;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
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
    private final AcertoConsignacaoRepository acertos = mock(AcertoConsignacaoRepository.class);
    private final ExcedenteAcertoRepository excedentes = mock(ExcedenteAcertoRepository.class);
    private final SituacaoFinanceiraConsignacaoService service = new SituacaoFinanceiraConsignacaoService(preAcertos, produtos, titulos, acertos, excedentes);

    // acerto confirmado de uma consignação com um item, nada devolvido: o valor do acerto é o preço
    private static AcertoConsignacao acerto(long id, long consignacaoId, String preco) {
        Consignacao c = new Consignacao();
        c.setId(consignacaoId);
        ConsignacaoProduto item = new ConsignacaoProduto();
        item.setPreco(new BigDecimal(preco));
        item.setQuantidade(1);
        c.getProdutos().add(item);
        AcertoConsignacao a = new AcertoConsignacao();
        a.setId(id);
        a.setConsignacao(c);
        a.setConfirmado(true);
        return a;
    }

    private static ContaReceber doAcerto(long id, AcertoConsignacao a, String valor, String recebido, SituacaoContaReceber situacao) {
        ContaReceber c = titulo(null, valor, recebido, situacao);
        c.setId(id);
        c.setAcerto(a);
        return c;
    }

    @Test
    void comAcertoConfirmadoValeOAcerto() {
        AcertoConsignacao quitado = acerto(21, 1, "80");
        AcertoConsignacao zerado = acerto(22, 2, "0");
        AcertoConsignacao semTitulo = acerto(23, 3, "70");
        AcertoConsignacao parcial = acerto(24, 4, "150");
        AcertoConsignacao excedente = acerto(25, 5, "60");
        PreAcertoConsignacao preDoQuitado = preAcerto(11, 1, "0");
        PreAcertoConsignacao preDoParcial = preAcerto(14, 4, "0");
        PreAcertoConsignacao preDoExcedente = preAcerto(15, 5, "0");
        when(preAcertos.findNaoCanceladosDasConsignacoes(any())).thenReturn(List.of(preDoQuitado, preDoParcial, preDoExcedente));
        var totais = List.of(total(11, "100"), total(14, "100"), total(15, "100"));
        when(produtos.buscarTotais(any())).thenReturn(totais);
        ContaReceber preParcial = titulo(preDoParcial, "100", "100", SituacaoContaReceber.RECEBIDO);
        preParcial.setId(1L);
        ContaReceber preExcedente = titulo(preDoExcedente, "100", "100", SituacaoContaReceber.RECEBIDO);
        preExcedente.setId(2L);
        when(titulos.findAtivosDosPreAcertos(any())).thenReturn(List.of(preParcial, preExcedente));
        when(acertos.findConfirmadosDasConsignacoes(any())).thenReturn(List.of(quitado, zerado, semTitulo, parcial, excedente));
        when(titulos.findAtivosDosAcertos(any())).thenReturn(List.of(
                doAcerto(3, quitado, "80", "80", SituacaoContaReceber.RECEBIDO),
                doAcerto(4, zerado, "0", "0", SituacaoContaReceber.RECEBIDO),
                doAcerto(5, parcial, "30", "10", SituacaoContaReceber.RECEBIDO_PARCIAL)));

        var r = service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(List.of(1L, 2L, 3L, 4L, 5L)));

        assertThat(r).allMatch(SituacaoFinanceiraConsignacaoDTOs.Item::acertoConfirmado);
        assertThat(r).extracting(SituacaoFinanceiraConsignacaoDTOs.Item::acertoId).containsExactly(21L, 22L, 23L, 24L, 25L);
        assertThat(r).extracting(SituacaoFinanceiraConsignacaoDTOs.Item::preAcertoId).containsExactly(11L, null, null, 14L, 15L);
        assertThat(r).extracting(i -> i.valorAcerto().toPlainString()).containsExactly("80.00", "0.00", "70.00", "150.00", "60.00");
        // parcial: saldo 20 + 20 do acerto ainda sem título (150 - 130); excedente nunca fica negativo
        assertThat(r).extracting(i -> i.valorEmAberto().toPlainString()).containsExactly("0.00", "0.00", "70.00", "40.00", "0.00");
        assertThat(r).extracting(i -> i.valorAbatido().toPlainString()).containsExactly("80.00", "0.00", "0.00", "110.00", "100.00");
        assertThat(r).extracting(SituacaoFinanceiraConsignacaoDTOs.Item::possuiTitulo).containsExactly(true, true, false, true, true);
        verify(acertos).carregarProdutosDasConsignacoes(any());
        verify(titulos).findAtivosDosAcertos(any());
    }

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
        assertThat(r).extracting(i -> i.valorEmAberto().toPlainString()).containsExactly("0.00", "0.00", "90.00", "180.00");
        assertThat(r).noneMatch(SituacaoFinanceiraConsignacaoDTOs.Item::acertoConfirmado);
        verify(acertos).findConfirmadosDasConsignacoes(any());
        verify(preAcertos).findNaoCanceladosDasConsignacoes(any());
        verify(produtos).buscarTotais(any());
        verify(titulos).findAtivosDosPreAcertos(any());
        verifyNoMoreInteractions(preAcertos, produtos, titulos, acertos);
        verify(excedentes).somaADestinarPorConsignacao(any());
    }

    @Test
    void listaVaziaNaoConsultaEEntradasInvalidasSaoRecusadas() {
        assertThat(service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(List.of()))).isEmpty();
        assertThatThrownBy(() -> service.consultar(null)).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(Arrays.asList(1L, null))))
                .isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(LongStream.rangeClosed(1, 501).boxed().toList())))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("500");
        verifyNoInteractions(preAcertos, produtos, titulos, acertos, excedentes);
    }

    @Test
    void exigeAMesmaPermissaoDoResumoFinanceiro() throws Exception {
        var rota = TituloConsignacaoController.class.getMethod("situacaoFinanceira", SituacaoFinanceiraConsignacaoDTOs.Request.class);
        var resumo = TituloConsignacaoController.class.getMethod("resumoPreAcerto", Long.class);
        assertThat(rota.getAnnotation(PreAuthorize.class).value()).isEqualTo(resumo.getAnnotation(PreAuthorize.class).value());
    }

    @Test
    void somaOsExcedentesADestinarDoPreAcertoEDoAcertoSoDeConsignacaoValida() {
        PreAcertoConsignacao p1 = preAcerto(11, 1, "0");
        when(preAcertos.findNaoCanceladosDasConsignacoes(any())).thenReturn(List.of(p1));
        var totais = List.of(total(11, "100"));
        when(produtos.buscarTotais(any())).thenReturn(totais);
        // consignação 1 (válida): 30 + 30 somados pela consulta; consignação 2 (cancelada/inexistente) tem linha na consulta mas não é considerada
        when(excedentes.somaADestinarPorConsignacao(any())).thenReturn(List.of(new Object[]{1L, new BigDecimal("60.00")}, new Object[]{2L, new BigDecimal("10.00")}));

        var r = service.consultar(new SituacaoFinanceiraConsignacaoDTOs.Request(List.of(1L, 2L, 3L)));

        assertThat(r).extracting(i -> i.valorExcedenteADestinar().toPlainString()).containsExactly("60.00", "0.00", "0.00");
    }
}
