package com.manager.app.financeiro;

import com.manager.app.financeiro.dto.ContaPagarRequestDTO;
import com.manager.app.financeiro.dto.ContaReceberRequestDTO;
import com.manager.app.financeiro.dto.PagamentoDTOs;
import com.manager.app.financeiro.dto.RecebimentoDTOs;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

// juros, multa e desconto previstos: validação, divisão em parcelas, restante após parciais e estorno, criação e baixa em lote (repositórios simulados)
class EncargosPrevistosTest {

    private static final LocalDate HOJE = LocalDate.now();

    private static BigDecimal v(String s) {
        return new BigDecimal(s);
    }

    private static EncargosPrevistos enc(String j, String m, String d) {
        return EncargosPrevistos.de(v(j), v(m), v(d));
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

    private static ContaReceber receber(String valor, EncargosPrevistos previstos) {
        ContaReceber c = new ContaReceber();
        c.setId(10L);
        c.setNumero(7L);
        c.setPagadorNome("Avulso");
        c.setDescricao("Venda");
        c.setValor(v(valor));
        c.setValorRecebido(BigDecimal.ZERO);
        c.setSituacao(SituacaoContaReceber.ABERTO);
        c.definirEncargosPrevistos(previstos);
        return c;
    }

    private static ContaReceberRecebimento recebimento(ContaReceber t, String principal, String j, String m, String d) {
        return RecebimentoCalculo.receber(t, banco(), forma(), HOJE, v(principal), v(j), v(m), v(d), null, null, HOJE).recebimento();
    }

    private static EncargosPrevistos.Restante restante(ContaReceber t, List<ContaReceberRecebimento> recebimentos) {
        TotaisRecebimento a = TotaisRecebimento.de(t.getId(), recebimentos);
        return t.encargosPrevistos().restante(a.juros(), a.multa(), a.desconto(), ContaReceberCalculo.valorAberto(t.getSituacao(), t.getValor(), t.getValorRecebido()));
    }

    // ---------- regras puras ----------

    @Test
    void divisaoDeixaADiferencaDeCentavosNaUltimaParcela() {
        var partes = enc("10.00", "0.02", "1.00").dividir(3);
        assertThat(partes).extracting(p -> p.juros().toPlainString()).containsExactly("3.33", "3.33", "3.34");
        assertThat(partes).extracting(p -> p.multa().toPlainString()).containsExactly("0.00", "0.00", "0.02");
        assertThat(partes).extracting(p -> p.desconto().toPlainString()).containsExactly("0.33", "0.33", "0.34");
    }

    @Test
    void descontoNaoPodeZerarNemSuperarValorMaisEncargos() {
        enc("5", "5", "19.99").validar(v("10"));
        assertThatThrownBy(() -> enc("5", "5", "20").validar(v("10"))).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> enc("0", "0", "10.01").validar(v("10"))).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> EncargosPrevistos.informados(v("-1"), null, null, EncargosPrevistos.NENHUM)).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> EncargosPrevistos.informados(null, v("1.001"), null, EncargosPrevistos.NENHUM)).isInstanceOf(ItemInvalidoException.class);
        // ausente mantém o atual; zero remove
        assertThat(EncargosPrevistos.informados(null, v("0"), null, enc("1", "2", "3"))).isEqualTo(enc("1", "0", "3"));
    }

    @Test
    void parciaisSucessivosConsomemSoOQueFoiAplicadoEOEstornoDevolve() {
        ContaReceber t = receber("100", enc("5", "5", "2"));
        assertThat(restante(t, List.of()).total()).isEqualByComparingTo("108");

        var r1 = recebimento(t, "40", "3", "5", "0");
        var depois1 = restante(t, List.of(r1));
        assertThat(depois1.juros()).isEqualByComparingTo("2");
        assertThat(depois1.multa()).isEqualByComparingTo("0");
        assertThat(depois1.desconto()).isEqualByComparingTo("2");
        assertThat(depois1.total()).isEqualByComparingTo("60");

        // aplicou mais que o previsto restante: o restante fica zero, nunca negativo
        var r2 = recebimento(t, "10", "7", "0", "5");
        var depois2 = restante(t, List.of(r1, r2));
        assertThat(depois2.juros()).isEqualByComparingTo("0");
        assertThat(depois2.desconto()).isEqualByComparingTo("0");
        assertThat(depois2.total()).isEqualByComparingTo("50");

        RecebimentoCalculo.estornarSemBanco(r2, "teste", null, LocalDateTime.now());
        assertThat(restante(t, List.of(r1, r2))).isEqualTo(depois1);
    }

    @Test
    void exemploDaRegraEQuitadoSemRestante() {
        ContaReceber t = receber("10", enc("5", "5", "2"));
        assertThat(restante(t, List.of()).total()).isEqualByComparingTo("18");
        var r = recebimento(t, "10", "7", "7", "7");
        assertThat(r.getValorTotal()).isEqualByComparingTo("17");
        assertThat(t.getSituacao()).isEqualTo(SituacaoContaReceber.RECEBIDO);
        assertThat(restante(t, List.of(r)).total()).isEqualByComparingTo("0");
    }

    @Test
    void descontoRestanteNuncaZeraOTotal() {
        ContaReceber t = receber("100", enc("0", "0", "50"));
        var r = recebimento(t, "90", "0", "0", "0");
        var resto = restante(t, List.of(r));
        assertThat(resto.desconto()).isEqualByComparingTo("9.99");
        assertThat(resto.total()).isEqualByComparingTo("0.01");
    }

    // ---------- criação ----------

    private final ContaReceberRepository titulos = mock(ContaReceberRepository.class);
    private final CategoriaReceitaRepository categoriasReceita = mock(CategoriaReceitaRepository.class);

    private ContaReceberService servicoReceber() {
        CategoriaReceita cat = new CategoriaReceita();
        cat.setId(1L);
        cat.setNome("Vendas");
        cat.setAtivo(true);
        when(categoriasReceita.findById(1L)).thenReturn(Optional.of(cat));
        return new ContaReceberService(titulos, mock(ContaReceberEventoRepository.class), null, null, null, null, categoriasReceita, null, null,
                mock(UsuarioAuditorAware.class), null, null, null, null, null);
    }

    private static ContaReceberRequestDTO pedido(String valor, ContaReceberRequestDTO.Parcelamento p, String j, String m, String d) {
        return new ContaReceberRequestDTO("Venda", null, "Avulso", null, 1L, null, v(valor), HOJE, null, HOJE, null, null, null, p, v(j), v(m), v(d));
    }

    @Test
    void parcelamentoDivideOsTotaisEntreOsTitulos() {
        var p = new ContaReceberRequestDTO.Parcelamento(3, HOJE, IntervaloParcelamento.MENSAL, null, null);
        var criados = servicoReceber().criarTitulos(pedido("100", p, "10", "0.01", "1"), null).titulos();
        assertThat(criados).extracting(c -> c.getValor().toPlainString()).containsExactly("33.33", "33.33", "33.34");
        assertThat(criados).extracting(c -> c.getJurosPrevisto().toPlainString()).containsExactly("3.33", "3.33", "3.34");
        assertThat(criados).extracting(c -> c.getMultaPrevista().toPlainString()).containsExactly("0.00", "0.00", "0.01");
        assertThat(criados).extracting(c -> c.getDescontoPrevisto().toPlainString()).containsExactly("0.33", "0.33", "0.34");
    }

    @Test
    void criacaoRecusaDescontoNoLimiteEPrevistosEmTituloDoSistema() {
        assertThatThrownBy(() -> servicoReceber().criarTitulos(pedido("10", null, "0", "0", "10"), null)).isInstanceOf(ItemInvalidoException.class);
        var origem = new ContaReceberService.Origem(null, null, null);
        assertThatThrownBy(() -> servicoReceber().criarTitulos(pedido("10", null, "1", "0", "0"), origem))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("gerados pelo sistema");
        verify(titulos, never()).save(any());
    }

    @Test
    void recusaPorDescontoInformaQualParcelaESeusValores() {
        var p = new ContaReceberRequestDTO.Parcelamento(3, HOJE, IntervaloParcelamento.MENSAL, null, List.of(v("98"), v("1"), v("1")));
        assertThatThrownBy(() -> servicoReceber().criarTitulos(pedido("100", p, "0", "0", "6"), null))
                .isInstanceOf(ItemInvalidoException.class).hasMessageStartingWith("Parcela 2/3:")
                .hasMessageContaining("2,00").hasMessageContaining("1,00");
        verify(titulos, never()).save(any());
    }

    @Test
    void recorrenciaNaoAceitaPrevistos() {
        CategoriaDespesaRepository categorias = mock(CategoriaDespesaRepository.class);
        CategoriaDespesa cat = new CategoriaDespesa();
        cat.setId(1L);
        cat.setNome("Aluguel");
        cat.setAtivo(true);
        when(categorias.findById(1L)).thenReturn(Optional.of(cat));
        ContaPagarRecorrenciaService recorrencia = mock(ContaPagarRecorrenciaService.class);
        ContaPagarService servico = new ContaPagarService(null, null, null, null, recorrencia, null, categorias, null, null, null, null, null,
                mock(UsuarioAuditorAware.class), null, null);
        var r = new ContaPagarRequestDTO("Aluguel", null, 1L, null, v("100"), HOJE, null, HOJE, null, null, null, null, null,
                new ContaPagarRequestDTO.Recorrencia(PeriodicidadeRecorrencia.MENSAL, null, null), null, null, null, v("1"), null, null);
        assertThatThrownBy(() -> servico.criar(r)).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("recorrente");
        verifyNoInteractions(recorrencia);
    }

    // ---------- baixa em lote ----------

    private static PlatformTransactionManager tm() {
        PlatformTransactionManager tm = mock(PlatformTransactionManager.class);
        when(tm.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus());
        return tm;
    }

    @Test
    void recebimentoEmLoteAplicaORestanteDeCadaTitulo() {
        ContaReceber t = receber("100", enc("5", "5", "2"));
        ContaReceberService contaService = mock(ContaReceberService.class);
        when(contaService.buscarComLock(10L)).thenReturn(t);
        ContaReceberRecebimentoRepository recebimentos = mock(ContaReceberRecebimentoRepository.class);
        // parcial anterior já aplicou 3 de juros
        when(recebimentos.totaisPorTitulo(List.of(10L))).thenReturn(List.of(
                new TotaisRecebimento(10L, v("3"), v("0"), v("3"), v("0"), v("0"), v("0"), v("0"))));
        when(recebimentos.save(any())).thenAnswer(i -> i.getArgument(0));
        BancoRepository bancos = mock(BancoRepository.class);
        when(bancos.findById(1L)).thenReturn(Optional.of(banco()));
        when(bancos.findByIdForUpdate(1L)).thenReturn(Optional.of(banco()));
        FormaPagamentoRepository formas = mock(FormaPagamentoRepository.class);
        when(formas.findById(1L)).thenReturn(Optional.of(forma()));
        var servico = new ContaReceberRecebimentoService(contaService, titulos, recebimentos, mock(ContaReceberEventoRepository.class),
                mock(MovimentacaoBancoRepository.class), bancos, formas, null, null, mock(UsuarioAuditorAware.class), tm(),
                mock(com.manager.app.infinitepay.LinkPagamentoCicloVida.class), mock(ExcedenteAcertoService.class), null);

        var r = servico.receberLote(new RecebimentoDTOs.Lote(List.of(10L), HOJE, 1L, 1L, null));

        assertThat(r.recebidos()).isEqualTo(1);
        assertThat(r.totalRecebido()).isEqualByComparingTo("105"); // 100 + 2 de juros + 5 de multa - 2 de desconto
        ArgumentCaptor<ContaReceberRecebimento> salvo = ArgumentCaptor.forClass(ContaReceberRecebimento.class);
        verify(recebimentos).save(salvo.capture());
        assertThat(salvo.getValue().getValorPrincipal()).isEqualByComparingTo("100");
        assertThat(salvo.getValue().getJuros()).isEqualByComparingTo("2");
        assertThat(t.getValorRecebido()).isEqualByComparingTo("100");
    }

    @Test
    void pagamentoEmLoteAplicaOPrevisto() {
        ContaPagar t = new ContaPagar();
        t.setId(20L);
        t.setNumero(3L);
        t.setDescricao("Fornecedor");
        t.setValor(v("200"));
        t.setValorPago(BigDecimal.ZERO);
        t.setSituacao(SituacaoContaPagar.ABERTO);
        t.definirEncargosPrevistos(enc("4", "1", "10"));
        ContaPagarService contaService = mock(ContaPagarService.class);
        when(contaService.buscarComLock(20L)).thenReturn(t);
        ContaPagarPagamentoRepository pagamentos = mock(ContaPagarPagamentoRepository.class);
        when(pagamentos.totaisPorTitulo(any())).thenReturn(List.of());
        when(pagamentos.save(any())).thenAnswer(i -> i.getArgument(0));
        BancoRepository bancos = mock(BancoRepository.class);
        when(bancos.findById(anyLong())).thenReturn(Optional.of(banco()));
        when(bancos.findByIdForUpdate(anyLong())).thenReturn(Optional.of(banco()));
        FormaPagamentoRepository formas = mock(FormaPagamentoRepository.class);
        when(formas.findById(1L)).thenReturn(Optional.of(forma()));
        var servico = new ContaPagarPagamentoService(contaService, mock(ContaPagarRepository.class), pagamentos, mock(ContaPagarEventoRepository.class),
                mock(MovimentacaoBancoRepository.class), bancos, formas, mock(MovimentacaoBancoService.class), null, mock(UsuarioAuditorAware.class), tm());

        var r = servico.pagarLote(new PagamentoDTOs.Lote(List.of(20L), HOJE, 1L, 1L, null));

        assertThat(r.pagos()).isEqualTo(1);
        assertThat(r.totalPago()).isEqualByComparingTo("195");
        assertThat(t.getValorPago()).isEqualByComparingTo("200");
    }
}
