package com.manager.app.financeiro;

import com.manager.app.acertoconsignacao.AcertoConsignacao;
import com.manager.app.acertoconsignacao.AcertoConsignacaoRepository;
import com.manager.app.cliente.Cliente;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.financeiro.dto.ExcedenteDTOs;
import com.manager.app.preacerto.PreAcertoConsignacao;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoEmUsoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// excedente do pré-acerto: recebimento manual acima do saldo (cálculo puro) e criação/estorno/destino (serviços com repositórios simulados)
class ExcedentePreAcertoTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 12, 7);

    private static BigDecimal v(String s) {
        return new BigDecimal(s);
    }

    private static Banco banco() {
        Banco b = new Banco();
        b.setId(1L);
        b.setNome("Caixa");
        b.setAtivo(true);
        return b;
    }

    private static FormaPagamento forma() {
        FormaPagamento f = new FormaPagamento();
        f.setId(1L);
        f.setNome("PIX");
        f.setAtivo(true);
        return f;
    }

    private static Cliente cliente(boolean ativo) {
        Cliente c = new Cliente();
        c.setId(UUID.randomUUID());
        c.setNome("Maria");
        c.setAtivo(ativo);
        return c;
    }

    private static ContaReceber titulo(String valor, boolean dePreAcerto) {
        ContaReceber c = new ContaReceber();
        c.setId(10L);
        c.setNumero(7L);
        c.setCliente(cliente(true));
        c.setDescricao("Pré-acerto");
        c.setValor(v(valor));
        c.setValorRecebido(BigDecimal.ZERO);
        c.setSituacao(SituacaoContaReceber.ABERTO);
        if (dePreAcerto) {
            PreAcertoConsignacao p = new PreAcertoConsignacao();
            p.setId(3L);
            Consignacao cons = new Consignacao();
            cons.setId(20L);
            p.setConsignacao(cons);
            c.setPreAcerto(p);
            c.setConsignacao(cons);
        }
        return c;
    }

    private static RecebimentoCalculo.ResultadoRecebimento receber(ContaReceber t, String principal, String juros, boolean permite, Boolean aceita) {
        return RecebimentoCalculo.receber(t, banco(), forma(), HOJE, v(principal), juros == null ? null : v(juros), null, null, null, null, HOJE, permite, aceita);
    }

    // ---------- cálculo do recebimento ----------

    @Test
    void recebimentoExatoNaoGeraExcedente() {
        ContaReceber t = titulo("100", true);
        var r = receber(t, "100", null, true, null);
        assertThat(r.excedente()).isEqualByComparingTo("0");
        assertThat(r.recebimento().getValorExcedente()).isEqualByComparingTo("0");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.RECEBIDO);
        assertThat(r.movimentacao().getValor()).isEqualByComparingTo("100");
    }

    @Test
    void aMaisNoPreAcertoLimitaOPrincipalQuitaOTituloEOBancoRecebeOTotal() {
        ContaReceber t = titulo("100", true);
        var r = receber(t, "130", null, true, true);
        assertThat(r.excedente()).isEqualByComparingTo("30");
        assertThat(r.recebimento().getValorPrincipal()).isEqualByComparingTo("100");
        assertThat(r.recebimento().getValorExcedente()).isEqualByComparingTo("30");
        assertThat(r.recebimento().getValorTotal()).isEqualByComparingTo("130");
        assertThat(t.getValorRecebido()).isEqualByComparingTo("100");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.RECEBIDO);
        assertThat(r.movimentacao().getValor()).isEqualByComparingTo("130");
    }

    @Test
    void semAceiteNadaEGravadoEARespostaEhConflitoComAPergunta() {
        ContaReceber t = titulo("100", true);
        assertThatThrownBy(() -> receber(t, "130", null, true, null)).isInstanceOf(ObjetoEmUsoException.class)
                .hasMessageContaining("supera o saldo em aberto").hasMessageContaining("excedente a destinar");
        assertThat(t.getValorRecebido()).isEqualByComparingTo("0");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.ABERTO);
    }

    @Test
    void tituloQueNaoEDePreAcertoContinuaRecusandoValorAcimaDoSaldo() {
        ContaReceber t = titulo("100", false);
        assertThatThrownBy(() -> receber(t, "130", null, false, true)).isInstanceOf(ItemInvalidoException.class)
                .hasMessageContaining("não pode ser superior ao valor em aberto");
    }

    @Test
    void baixaAutomaticaEViaComumContinuamRecusandoAcimaDoSaldo() {
        ContaReceber t = titulo("100", true);
        assertThatThrownBy(() -> RecebimentoCalculo.receber(t, banco(), forma(), HOJE, v("130"), null, null, null, null, null, HOJE))
                .isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void parcialMaisAMais() {
        ContaReceber t = titulo("100", true);
        receber(t, "40", null, true, null); // parcial exato
        var r = receber(t, "100", null, true, true); // saldo 60
        assertThat(r.excedente()).isEqualByComparingTo("40");
        assertThat(t.getValorRecebido()).isEqualByComparingTo("100");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.RECEBIDO);
    }

    @Test
    void jurosEntramNoTotalSemAlterarOExcedente() {
        ContaReceber t = titulo("100", true);
        var r = receber(t, "110", "5", true, true);
        assertThat(r.excedente()).isEqualByComparingTo("10");
        assertThat(r.recebimento().getValorTotal()).isEqualByComparingTo("115");
    }

    @Test
    void tituloQuitadoOuCanceladoContinuaRecusando() {
        ContaReceber quitado = titulo("100", true);
        quitado.setValorRecebido(v("100"));
        quitado.setSituacao(SituacaoContaReceber.RECEBIDO);
        assertThatThrownBy(() -> receber(quitado, "10", null, true, true)).isInstanceOf(ItemInvalidoException.class);
        ContaReceber cancelado = titulo("100", true);
        cancelado.setSituacao(SituacaoContaReceber.CANCELADO);
        assertThatThrownBy(() -> receber(cancelado, "10", null, true, true)).isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void permiteExcedenteSoEmPreAcertoComSaldo() {
        assertThat(ContaReceberMapper.permiteExcedente(titulo("100", true))).isTrue();
        assertThat(ContaReceberMapper.permiteExcedente(titulo("100", false))).isFalse();
        ContaReceber quitado = titulo("100", true);
        quitado.setSituacao(SituacaoContaReceber.RECEBIDO);
        assertThat(ContaReceberMapper.permiteExcedente(quitado)).isFalse();
    }

    // ---------- serviço do excedente ----------

    ExcedenteAcertoRepository repo = mock(ExcedenteAcertoRepository.class);
    ExcedenteAcertoEventoRepository eventos = mock(ExcedenteAcertoEventoRepository.class);
    ContaReceberRepository contaReceberRepo = mock(ContaReceberRepository.class);
    AcertoConsignacaoRepository acertoRepo = mock(AcertoConsignacaoRepository.class);
    UsuarioAuditorAware auditor = mock(UsuarioAuditorAware.class);
    ExcedenteAcertoService service;

    @BeforeEach
    void setUp() {
        when(auditor.getCurrentAuditor()).thenReturn(Optional.empty());
        service = new ExcedenteAcertoService(repo, eventos, contaReceberRepo, acertoRepo, mock(ContaPagarRepository.class), auditor, null);
    }

    private static ContaReceberRecebimento recebimento(long id) {
        ContaReceberRecebimento r = new ContaReceberRecebimento();
        r.setId(id);
        return r;
    }

    @Test
    void criaExcedenteDoPreAcertoADestinarLigadoAoRecebimento() {
        ContaReceber t = titulo("100", true);
        ExcedenteDTOs.Resumo r = service.criarDoRecebimento(t, recebimento(55L), v("30"));
        ArgumentCaptor<ExcedenteAcerto> cap = ArgumentCaptor.forClass(ExcedenteAcerto.class);
        verify(repo).save(cap.capture());
        ExcedenteAcerto e = cap.getValue();
        assertThat(e.getOrigem()).isEqualTo(ExcedenteAcerto.Origem.PRE_ACERTO);
        assertThat(e.getAcerto()).isNull();
        assertThat(e.getRecebimentoId()).isEqualTo(55L);
        assertThat(e.getPreAcertoId()).isEqualTo(3L);
        assertThat(e.getContaReceberId()).isEqualTo(10L);
        assertThat(e.getSituacao()).isEqualTo(ExcedenteAcerto.Situacao.A_DESTINAR);
        assertThat(r.origem()).isEqualTo("PRE_ACERTO");
        verify(eventos).save(any());
    }

    @Test
    void clienteInativoNaoGeraExcedente() {
        ContaReceber t = titulo("100", true);
        t.setCliente(cliente(false));
        assertThatThrownBy(() -> service.criarDoRecebimento(t, recebimento(1L), v("5"))).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("desativado");
        verify(repo, never()).save(any());
    }

    @Test
    void estornoCancelaExcedenteADestinarJunto() {
        ExcedenteAcerto e = new ExcedenteAcerto();
        e.setOrigem(ExcedenteAcerto.Origem.PRE_ACERTO);
        e.setSituacao(ExcedenteAcerto.Situacao.A_DESTINAR);
        when(repo.findByRecebimentoIdForUpdate(55L)).thenReturn(Optional.of(e));
        service.cancelarDoRecebimento(55L, "erro de digitação");
        assertThat(e.getSituacao()).isEqualTo(ExcedenteAcerto.Situacao.CANCELADO);
        verify(eventos).save(any());
    }

    @Test
    void estornoComExcedenteJaDestinadoEhBloqueado() {
        for (ExcedenteAcerto.Situacao s : List.of(ExcedenteAcerto.Situacao.CREDITO, ExcedenteAcerto.Situacao.DEVOLUCAO)) {
            ExcedenteAcerto e = new ExcedenteAcerto();
            e.setSituacao(s);
            when(repo.findByRecebimentoIdForUpdate(55L)).thenReturn(Optional.of(e));
            assertThatThrownBy(() -> service.cancelarDoRecebimento(55L, "motivo")).isInstanceOf(ItemInvalidoException.class)
                    .hasMessageContaining("Desfaça o destino do excedente antes de estornar o recebimento");
            assertThat(e.getSituacao()).isEqualTo(s);
        }
    }

    @Test
    void estornoSemExcedenteNaoFazNada() {
        when(repo.findByRecebimentoIdForUpdate(9L)).thenReturn(Optional.empty());
        service.cancelarDoRecebimento(9L, "motivo");
        verify(repo, never()).save(any());
    }

    @Test
    void semDuplaContagemComOAcertoOExcedenteDoAcertoUsaSoOPrincipalAbatido() {
        // acerto de 100; o título do pré-acerto (100) recebeu 130: principal abatido 100 (valorRecebido), excedente do pré-acerto 30 FORA da conta do acerto
        ContaReceber t = titulo("100", true);
        t.setValorRecebido(v("100"));
        t.setSituacao(SituacaoContaReceber.RECEBIDO);
        AcertoConsignacao acerto = mock(AcertoConsignacao.class);
        when(acerto.getConfirmado()).thenReturn(true);
        when(acerto.getValorTotalComDesconto()).thenReturn(v("100"));
        when(acertoRepo.findByConsignacaoId(20L)).thenReturn(Optional.of(acerto));
        when(contaReceberRepo.findAtivosDaConsignacao(20L)).thenReturn(List.of(t));
        when(repo.findByConsignacaoIdForUpdate(20L)).thenReturn(Optional.empty());
        service.sincronizar(20L);
        verify(repo, never()).save(any()); // nenhum excedente do acerto: o mesmo dinheiro não vira dois excedentes
    }

    @Test
    void excedenteDoAcertoContinuaIdenticoQuandoORecebidoSupera() {
        ContaReceber t = titulo("100", true);
        t.setValorRecebido(v("100"));
        AcertoConsignacao acerto = mock(AcertoConsignacao.class);
        when(acerto.getConfirmado()).thenReturn(true);
        when(acerto.getValorTotalComDesconto()).thenReturn(v("80"));
        Consignacao cons = new Consignacao();
        cons.setId(20L);
        cons.setCliente(cliente(true));
        when(acerto.getConsignacao()).thenReturn(cons);
        when(acerto.getId()).thenReturn(4L);
        when(acertoRepo.findByConsignacaoId(20L)).thenReturn(Optional.of(acerto));
        when(contaReceberRepo.findAtivosDaConsignacao(20L)).thenReturn(List.of(t));
        when(repo.findByConsignacaoIdForUpdate(20L)).thenReturn(Optional.empty());
        service.sincronizar(20L);
        ArgumentCaptor<ExcedenteAcerto> cap = ArgumentCaptor.forClass(ExcedenteAcerto.class);
        verify(repo).save(cap.capture());
        assertThat(cap.getValue().getValor()).isEqualByComparingTo("20");
        assertThat(cap.getValue().getOrigem()).isEqualTo(ExcedenteAcerto.Origem.ACERTO);
    }

    // ---------- destino (crédito / devolução) ----------

    @Test
    void destinoCreditoGeraLoteComOrigemPreAcerto() {
        CreditoClienteLoteRepository lotes = mock(CreditoClienteLoteRepository.class);
        CreditoClienteService credito = new CreditoClienteService(lotes, mock(CreditoClienteMovimentoRepository.class), repo, eventos, null, null,
                mock(ContaPagarRepository.class), auditor, null);
        ExcedenteAcerto e = new ExcedenteAcerto();
        e.setId(8L);
        e.setOrigem(ExcedenteAcerto.Origem.PRE_ACERTO);
        e.setPreAcertoId(3L);
        e.setCliente(cliente(true));
        Consignacao cons = new Consignacao();
        cons.setId(20L);
        e.setConsignacao(cons);
        e.setValor(v("30"));
        when(repo.findByIdForUpdate(8L)).thenReturn(Optional.of(e));
        credito.destinar(8L, "CREDITO", null);
        ArgumentCaptor<CreditoClienteLote> cap = ArgumentCaptor.forClass(CreditoClienteLote.class);
        verify(lotes).save(cap.capture());
        assertThat(cap.getValue().getOrigemTipo()).isEqualTo(CreditoClienteLote.Origem.EXCEDENTE_PRE_ACERTO);
        assertThat(cap.getValue().getOrigemId()).isEqualTo(8L);
        assertThat(e.getSituacao()).isEqualTo(ExcedenteAcerto.Situacao.CREDITO);
    }
}
