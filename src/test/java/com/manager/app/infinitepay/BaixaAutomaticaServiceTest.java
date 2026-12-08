package com.manager.app.infinitepay;

import com.manager.app.financeiro.Banco;
import com.manager.app.financeiro.ContaReceber;
import com.manager.app.financeiro.ContaReceberRecebimento;
import com.manager.app.financeiro.ContaReceberRecebimentoService;
import com.manager.app.financeiro.ContaReceberService;
import com.manager.app.financeiro.FormaPagamento;
import com.manager.app.financeiro.SituacaoContaReceber;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

// processamento da fila com receptor, InfinitePay e repositórios simulados (sem rede nem banco): idempotência, payment_check, valores, duplicidade,
// link desconhecido, eventos de estorno, falha de rede sem ack e serialização de duas buscas simultâneas
class BaixaAutomaticaServiceTest {

    private final ReceptorClient receptor = mock(ReceptorClient.class);
    private final InfinitePayAutomaticoService automatico = mock(InfinitePayAutomaticoService.class);
    private final InfinitePayConfiguracaoService configuracao = mock(InfinitePayConfiguracaoService.class);
    private final InfinitePayClient client = mock(InfinitePayClient.class);
    private final InfinitePayEventoRepository eventos = mock(InfinitePayEventoRepository.class);
    private final ContaReceberLinkPagamentoRepository links = mock(ContaReceberLinkPagamentoRepository.class);
    private final ContaReceberService contaReceberService = mock(ContaReceberService.class);
    private final ContaReceberRecebimentoService recebimentoService = mock(ContaReceberRecebimentoService.class);
    private final TravaAdvisory trava = mock(TravaAdvisory.class);
    private final PlatformTransactionManager tm = mock(PlatformTransactionManager.class);

    private final Map<Long, InfinitePayEvento> banco = new ConcurrentHashMap<>();
    private final AtomicLong seq = new AtomicLong();
    private BaixaAutomaticaService service;
    private ContaReceber titulo;
    private ContaReceberLinkPagamento link;

    @BeforeEach
    void preparar() {
        when(tm.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus());
        when(eventos.findByTransactionNsuAndEvento(anyString(), anyString())).thenAnswer(i ->
                banco.values().stream().filter(e -> e.getTransactionNsu().equals(i.getArgument(0)) && e.getEvento().equals(i.getArgument(1))).findFirst());
        when(eventos.saveAndFlush(any())).thenAnswer(i -> guardar(i.getArgument(0)));
        when(eventos.save(any())).thenAnswer(i -> guardar(i.getArgument(0)));
        when(eventos.findById(anyLong())).thenAnswer(i -> Optional.ofNullable(banco.get(i.<Long>getArgument(0))));
        when(eventos.findByStatusInOrderByIdAsc(any())).thenAnswer(i -> {
            java.util.Collection<InfinitePayEvento.Status> st = i.getArgument(0);
            return banco.values().stream().filter(e -> st.contains(e.getStatus())).sorted(java.util.Comparator.comparing(InfinitePayEvento::getId)).toList();
        });
        when(eventos.countByStatus(any())).thenAnswer(i -> banco.values().stream().filter(e -> e.getStatus() == i.getArgument(0)).count());

        Banco b = new Banco();
        b.setId(1L);
        b.setNome("Banco teste");
        b.setAtivo(true);
        titulo = new ContaReceber();
        titulo.setId(7L);
        titulo.setValor(new BigDecimal("15.00"));
        titulo.setValorRecebido(BigDecimal.ZERO);
        titulo.setSituacao(SituacaoContaReceber.ABERTO);
        link = new ContaReceberLinkPagamento();
        link.setId(5L);
        link.setContaReceber(titulo);
        link.setOrderNsu("CR-7-0");
        link.setValor(new BigDecimal("15.00"));
        link.setModo(ModoLinkPagamento.AUTOMATICO);
        link.setStatus(StatusLinkPagamento.ATIVO);
        link.setBanco(b);
        when(links.findIdByOrderNsu("CR-7-0")).thenReturn(Optional.of(5L));
        when(links.findById(5L)).thenReturn(Optional.of(link));
        when(contaReceberService.buscarComLock(7L)).thenReturn(titulo);

        when(automatico.receptor()).thenReturn(new InfinitePayAutomaticoService.Receptor("https://pagamentos.exemplo.com.br", "segredo"));
        when(automatico.baixaAutomaticaAtiva()).thenReturn(true);
        FormaPagamento cartao = new FormaPagamento();
        cartao.setId(11L);
        cartao.setNome("Cartão de crédito");
        when(automatico.formaPorCaptura(anyString())).thenReturn(cartao);
        when(configuracao.credenciais()).thenReturn(new InfinitePayConfiguracaoService.Credenciais("tag", "chave"));
        when(recebimentoService.receberAutomatico(any(), anyLong(), any(), any(), any(), any(), any(), any(), any())).thenAnswer(i -> {
            ContaReceberRecebimento r = new ContaReceberRecebimento();
            r.setId(99L);
            titulo.setSituacao(SituacaoContaReceber.RECEBIDO);
            titulo.setValorRecebido(i.getArgument(4));
            link.setStatus(StatusLinkPagamento.PAGO_AUTOMATICO); // como o serviço real marca o link
            return r;
        });
        service = new BaixaAutomaticaService(receptor, automatico, configuracao, client, eventos, links, contaReceberService, recebimentoService, trava,
                JsonMapper.builder().build(), tm);
    }

    private InfinitePayEvento guardar(InfinitePayEvento e) {
        if (e.getId() == null) e.setId(seq.incrementAndGet());
        banco.put(e.getId(), e);
        return e;
    }

    private static String pagamento(String evento, String order, String nsu, long amount, long pago) {
        return "{\"event\":\"" + evento + "\",\"invoice_slug\":\"slug\",\"amount\":" + amount + ",\"paid_amount\":" + pago
                + ",\"installments\":3,\"capture_method\":\"credit_card\",\"transaction_nsu\":\"" + nsu + "\",\"order_nsu\":\"" + order + "\"}";
    }

    private static ReceptorClient.ItemFila item(long id, String evento, String corpo, String nsu) {
        return new ReceptorClient.ItemFila(id, "2026-11-23T10:00:00Z", evento, "CR-7-0", nsu, "slug", corpo);
    }

    private void fila(ReceptorClient.ItemFila... itens) {
        when(receptor.buscarFila(anyInt())).thenReturn(List.of(itens)).thenReturn(List.of());
    }

    private void confirmaPago(long amount, long pago) {
        doReturn(new InfinitePayClient.PagamentoVerificado(true, true, amount, pago, 3, "credit_card")).when(client)
                .verificarPagamento(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    private InfinitePayEvento unico() {
        assertEquals(1, banco.size());
        return banco.values().iterator().next();
    }

    @Test
    void pagamentoConfirmadoBaixaPeloValorDoTituloEGuardaATaxa() {
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1500, 1510), "T1"));
        confirmaPago(1500, 1510);
        BaixaAutomaticaService.Resumo r = service.ciclo();
        assertEquals(1, r.getBaixados());
        assertEquals(InfinitePayEvento.Status.PROCESSADO, unico().getStatus());
        verify(recebimentoService).receberAutomatico(eq(titulo), eq(1L), any(), any(), eq(new BigDecimal("15.00")), eq(new BigDecimal("0.10")), anyString(), eq(link), eq("T1"));
        verify(receptor).ack(List.of(1L));
    }

    @Test
    void valorPagoIgualAoCobradoNaoTemTaxa() {
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1500, 1500), "T1"));
        confirmaPago(1500, 1500);
        service.ciclo();
        verify(recebimentoService).receberAutomatico(any(), anyLong(), any(), any(), eq(new BigDecimal("15.00")), eq(new BigDecimal("0.00")), anyString(), any(), anyString());
    }

    @Test
    void valorPagoMenorVaiParaRevisaoSemBaixar() {
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1500, 1400), "T1"));
        confirmaPago(1500, 1400);
        BaixaAutomaticaService.Resumo r = service.ciclo();
        assertEquals(1, r.getRevisao());
        assertEquals(InfinitePayEvento.Status.REVISAO, unico().getStatus());
        assertTrue(unico().getMotivo().contains("menor"));
        verifyNoInteractions(recebimentoService);
    }

    @Test
    void paymentCheckNaoPagoNaoBaixa() {
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1500, 1500), "T1"));
        when(client.verificarPagamento(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new InfinitePayClient.PagamentoVerificado(true, false, 1500, 0, null, null));
        service.ciclo();
        assertEquals(InfinitePayEvento.Status.IGNORADO, unico().getStatus());
        verifyNoInteractions(recebimentoService);
    }

    @Test
    void tituloJaQuitadoVaiParaRevisaoComoDuplicidade() {
        titulo.setSituacao(SituacaoContaReceber.RECEBIDO);
        titulo.setValorRecebido(new BigDecimal("15.00"));
        link.setStatus(StatusLinkPagamento.ENCERRADO_TITULO_RECEBIDO);
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1500, 1500), "T1"));
        confirmaPago(1500, 1500);
        service.ciclo();
        assertEquals(InfinitePayEvento.Status.REVISAO, unico().getStatus());
        assertTrue(unico().getMotivo().contains("duplicidade"));
        verifyNoInteractions(recebimentoService);
    }

    @Test
    void linkDesconhecidoVaiParaRevisaoSemChamarAInfinitePay() {
        when(links.findIdByOrderNsu("OUTRO")).thenReturn(Optional.empty());
        fila(item(1, "paid", pagamento("paid", "OUTRO", "T9", 1500, 1500), "T9"));
        service.ciclo();
        assertEquals(InfinitePayEvento.Status.REVISAO, unico().getStatus());
        assertTrue(unico().getMotivo().contains("desconhecido"));
        verifyNoInteractions(client, recebimentoService);
    }

    @Test
    void estornoEPayloadInesperadoViramRevisaoSemBaixar() {
        fila(item(1, "refunded", pagamento("refunded", "CR-7-0", "T2", 1500, 1500), "T2"), item(2, "paid", "isto não é json", "T3"));
        service.ciclo();
        assertEquals(2, banco.size());
        assertTrue(banco.values().stream().allMatch(e -> e.getStatus() == InfinitePayEvento.Status.REVISAO));
        verifyNoInteractions(client, recebimentoService);
    }

    @Test
    void reenvioDoMesmoEventoNaoDuplicaNemBaixaDuasVezes() {
        String corpo = pagamento("paid", "CR-7-0", "T1", 1500, 1500);
        when(receptor.buscarFila(anyInt())).thenReturn(List.of(item(1, "paid", corpo, "T1")))
                .thenReturn(List.of(item(2, "paid", corpo, "T1")));
        confirmaPago(1500, 1500);
        service.ciclo();
        service.ciclo();
        assertEquals(1, banco.size());
        verify(recebimentoService, times(1)).receberAutomatico(any(), anyLong(), any(), any(), any(), any(), any(), any(), any());
        verify(receptor).ack(List.of(1L));
        verify(receptor).ack(List.of(2L)); // o duplicado também é confirmado, para sair da fila
    }

    @Test
    void falhaDeRedeNaBuscaNaoConfirmaNada() {
        when(receptor.buscarFila(anyInt())).thenThrow(new InfinitePayApiException("Receptor fora do ar."));
        BaixaAutomaticaService.Resumo r = service.ciclo();
        assertEquals(1, r.getErros());
        verify(receptor, never()).ack(anyList());
        assertTrue(banco.isEmpty());
    }

    @Test
    void falhaAoGuardarOEventoNaoConfirmaOItem() {
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1500, 1500), "T1"));
        doThrow(new IllegalStateException("banco fora")).when(eventos).saveAndFlush(any());
        BaixaAutomaticaService.Resumo r = service.ciclo();
        assertEquals(1, r.getErros());
        verify(receptor, never()).ack(anyList());
    }

    @Test
    void falhaDeRedeNoPaymentCheckGeraErroTemporarioETentaDepois() {
        when(receptor.buscarFila(anyInt())).thenReturn(List.of(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1500, 1500), "T1"))).thenReturn(List.of());
        doThrow(new InfinitePayApiException("fora do ar")).when(client).verificarPagamento(anyString(), anyString(), anyString(), anyString(), anyString());
        service.ciclo();
        assertEquals(InfinitePayEvento.Status.ERRO_TEMPORARIO, unico().getStatus());
        verify(receptor).ack(List.of(1L)); // já guardado no ERP: pode confirmar
        // volta o serviço: o próximo ciclo processa o pendente
        confirmaPago(1500, 1500);
        service.ciclo();
        assertEquals(InfinitePayEvento.Status.PROCESSADO, unico().getStatus());
    }

    @Test
    void comInterruptorDesligadoGuardaMasNaoProcessa() {
        when(automatico.baixaAutomaticaAtiva()).thenReturn(false);
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1500, 1500), "T1"));
        service.ciclo();
        assertEquals(InfinitePayEvento.Status.RECEBIDO, unico().getStatus());
        verifyNoInteractions(client, recebimentoService);
    }

    @Test
    void duasBuscasSimultaneasProcessamUmaSoVez() throws Exception {
        String corpo = pagamento("paid", "CR-7-0", "T1", 1500, 1500);
        AtomicInteger buscas = new AtomicInteger();
        // a primeira busca devolve o item (e demora); as demais devolvem a mesma fila já confirmada (vazia)
        when(receptor.buscarFila(anyInt())).thenAnswer(i -> {
            if (buscas.getAndIncrement() == 0) {
                Thread.sleep(200);
                return List.of(item(1, "paid", corpo, "T1"));
            }
            return List.of();
        });
        confirmaPago(1500, 1500);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch largada = new CountDownLatch(1);
        Future<?> a = pool.submit(() -> {
            largada.await();
            return service.sincronizar();
        });
        Future<?> b = pool.submit(() -> {
            largada.await();
            return service.sincronizar();
        });
        largada.countDown();
        a.get();
        b.get();
        pool.shutdown();
        verify(recebimentoService, times(1)).receberAutomatico(any(), anyLong(), any(), any(), any(), any(), any(), any(), any());
        assertEquals(1, banco.size());
    }

    // formato real do webhook: "settled" sem transaction_nsu (chave sha256 no receptor) chega antes do "paid"
    private static String settledSemTransacao() {
        return "{\"event_type\":\"settled\",\"invoice_slug\":\"slug\",\"invoice_type\":\"external_checkout\",\"amount\":1500,\"order_nsu\":\"CR-7-0\",\"items\":[]}";
    }

    private static String paidReal(String nsu) {
        return "{\"event_type\":\"paid\",\"invoice_slug\":\"slug\",\"amount\":1500,\"paid_amount\":1500,\"installments\":1,\"capture_method\":\"pix\",\"transaction_nsu\":\"" + nsu + "\",\"order_nsu\":\"CR-7-0\"}";
    }

    @Test
    void settledSozinhoDentroDaJanelaNaoViraRevisaoNemPerdeOAviso() {
        fila(item(1, "desconhecido", settledSemTransacao(), "sha256:abc"));
        BaixaAutomaticaService.Resumo r = service.ciclo();
        assertEquals(0, r.getRevisao());
        assertEquals(InfinitePayEvento.Status.RECEBIDO, unico().getStatus());
        verify(receptor).ack(List.of(1L)); // guardado no ERP: o receptor não reentrega
        verifyNoInteractions(recebimentoService);
        verifyNoInteractions(client);
    }

    @Test
    void settledSozinhoAposAJanelaVaiParaRevisao() {
        service.janelaAvisoSemTransacaoSegundos = 0;
        fila(item(1, "desconhecido", settledSemTransacao(), "sha256:abc"));
        BaixaAutomaticaService.Resumo r = service.ciclo();
        assertEquals(1, r.getRevisao());
        assertEquals(InfinitePayEvento.Status.REVISAO, unico().getStatus());
        assertEquals("PAYLOAD_INESPERADO", unico().getMotivoCodigo());
        verifyNoInteractions(recebimentoService);
    }

    @Test
    void settledEPaidNaMesmaBuscaBaixaUmaVezESettledEhIgnorado() {
        confirmaPago(1500, 1500);
        fila(item(1, "desconhecido", settledSemTransacao(), "sha256:abc"), item(2, "desconhecido", paidReal("T9"), "T9"));
        BaixaAutomaticaService.Resumo r = service.ciclo();
        assertEquals(1, r.getBaixados());
        assertEquals(0, r.getRevisao());
        verify(recebimentoService, times(1)).receberAutomatico(any(), anyLong(), any(), any(), any(), any(), anyString(), any(), eq("T9"));
        assertEquals(InfinitePayEvento.Status.IGNORADO, banco.get(1L).getStatus());
        assertEquals(InfinitePayEvento.Status.PROCESSADO, banco.get(2L).getStatus());
    }

    @Test
    void settledSozinhoEDepoisPaidEmOutraBuscaBaixaEIgnoraOSettled() {
        fila(item(1, "desconhecido", settledSemTransacao(), "sha256:abc"));
        service.ciclo();
        assertEquals(InfinitePayEvento.Status.RECEBIDO, banco.get(1L).getStatus());
        confirmaPago(1500, 1500);
        fila(item(2, "desconhecido", paidReal("T9"), "T9"));
        BaixaAutomaticaService.Resumo r = service.ciclo();
        assertEquals(1, r.getBaixados());
        assertEquals(InfinitePayEvento.Status.IGNORADO, banco.get(1L).getStatus());
    }

    private void linkComEncargos() {
        link.setValorPrincipal(new BigDecimal("15.00"));
        link.setJuros(new BigDecimal("2.00"));
        link.setMulta(new BigDecimal("1.00"));
        link.setDesconto(new BigDecimal("0.50"));
        link.setValor(new BigDecimal("17.50"));
        ContaReceberRecebimento rec = new ContaReceberRecebimento();
        rec.setId(99L);
        when(recebimentoService.receberAutomaticoComposto(any(), anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(rec);
    }

    @Test
    void baixaDeLinkComEncargosSeparaPrincipalJurosMultaEDesconto() {
        linkComEncargos();
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1750, 1750), "T1"));
        confirmaPago(1750, 1750);
        assertEquals(1, service.ciclo().getBaixados());
        verify(recebimentoService).receberAutomaticoComposto(eq(titulo), eq(1L), any(), any(), eq(new BigDecimal("15.00")), eq(new BigDecimal("2.00")),
                eq(new BigDecimal("1.00")), eq(new BigDecimal("0.50")), eq(new BigDecimal("0.00")), anyString(), eq(link), eq("T1"));
    }

    @Test
    void linkComEncargosSomaODescontoPercentualEPagamentoAposBaixaParcialVaiParaRevisao() {
        linkComEncargos();
        link.setDescontoCartao(new BigDecimal("10"));
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1750, 1575), "T1"));
        confirmaPago(1750, 1575);
        service.ciclo();
        verify(recebimentoService).receberAutomaticoComposto(any(), anyLong(), any(), any(), eq(new BigDecimal("15.00")), any(), any(),
                eq(new BigDecimal("2.25")), any(), anyString(), any(), anyString());

        // saldo menor que o principal do link (houve baixa manual): revisão
        banco.clear();
        titulo.setSituacao(SituacaoContaReceber.RECEBIDO_PARCIAL);
        titulo.setValorRecebido(new BigDecimal("5.00"));
        link.setStatus(StatusLinkPagamento.ATIVO);
        clearInvocations(recebimentoService);
        fila(item(2, "paid", pagamento("paid", "CR-7-0", "T2", 1750, 1750), "T2"));
        confirmaPago(1750, 1750);
        assertEquals(1, service.ciclo().getRevisao());
        verifyNoInteractions(recebimentoService);
    }

    @Test
    void avisosDaInfinitePayVinculamOLinkSemBaixarNemMudarStatus() {
        int n = 0;
        for (String evento : List.of("payment_failed", "refunded", "canceled")) {
            banco.clear();
            n++;
            fila(item(n, evento, pagamento(evento, "CR-7-0", "S" + n, 1500, 1500), "S" + n));
            assertEquals(1, service.ciclo().getRevisao());
            assertSame(link, unico().getLink());
            assertEquals(MotivoRevisao.EVENTO_INFORMATIVO.name(), unico().getMotivoCodigo());
            assertEquals(evento.equals("payment_failed"), unico().getMotivo().contains("nenhum valor foi recebido"));
        }
        assertEquals(StatusLinkPagamento.ATIVO, link.getStatus());
        assertEquals(SituacaoContaReceber.ABERTO, titulo.getSituacao());
        verifyNoInteractions(recebimentoService);
    }

    // baixa composta de ponta a ponta com o serviço de recebimento REAL (só os repositórios são simulados)
    @Test
    void baixaCompostaRealGravaAComposicaoEAbateSoOPrincipal() {
        linkComEncargos();
        var recebimentos = mock(com.manager.app.financeiro.ContaReceberRecebimentoRepository.class);
        var movimentacoes = mock(com.manager.app.financeiro.MovimentacaoBancoRepository.class);
        var bancos = mock(com.manager.app.financeiro.BancoRepository.class);
        when(bancos.findByIdForUpdate(1L)).thenReturn(Optional.of(link.getBanco()));
        when(recebimentos.save(any())).thenAnswer(i -> {
            ContaReceberRecebimento r = i.getArgument(0);
            r.setId(77L);
            return r;
        });
        FormaPagamento forma = new FormaPagamento();
        forma.setId(11L);
        forma.setNome("Cartão de crédito");
        forma.setAtivo(true);
        when(automatico.formaPorCaptura(anyString())).thenReturn(forma);
        titulo.setNumero(7L);
        titulo.setDescricao("Venda");
        titulo.setPagadorNome("Pagador de teste");
        ContaReceberRecebimentoService real = new ContaReceberRecebimentoService(contaReceberService,
                mock(com.manager.app.financeiro.ContaReceberRepository.class), recebimentos, mock(com.manager.app.financeiro.ContaReceberEventoRepository.class),
                movimentacoes, bancos, null, null, null, null, tm, mock(LinkPagamentoCicloVida.class),
                mock(com.manager.app.financeiro.ExcedenteAcertoService.class), null);
        BaixaAutomaticaService comServicoReal = new BaixaAutomaticaService(receptor, automatico, configuracao, client, eventos, links, contaReceberService, real, trava,
                JsonMapper.builder().build(), tm);
        fila(item(1, "paid", pagamento("paid", "CR-7-0", "T1", 1750, 1750), "T1"));
        confirmaPago(1750, 1750);

        assertEquals(1, comServicoReal.ciclo().getBaixados());

        var rec = org.mockito.ArgumentCaptor.forClass(ContaReceberRecebimento.class);
        verify(recebimentos).save(rec.capture());
        assertEquals(new BigDecimal("15.00"), rec.getValue().getValorPrincipal());
        assertEquals(new BigDecimal("2.00"), rec.getValue().getJuros());
        assertEquals(new BigDecimal("1.00"), rec.getValue().getMulta());
        assertEquals(new BigDecimal("0.50"), rec.getValue().getDesconto());
        assertEquals(new BigDecimal("17.50"), rec.getValue().getValorTotal());
        var mov = org.mockito.ArgumentCaptor.forClass(com.manager.app.financeiro.MovimentacaoBanco.class);
        verify(movimentacoes).save(mov.capture());
        assertEquals(new BigDecimal("17.50"), mov.getValue().getValor());
        assertEquals(0, new BigDecimal("15.00").compareTo(titulo.getValorRecebido()));
        assertEquals(SituacaoContaReceber.RECEBIDO, titulo.getSituacao());
    }
}
