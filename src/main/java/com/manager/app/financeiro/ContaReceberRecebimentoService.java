package com.manager.app.financeiro;

import com.manager.app.financeiro.dto.EstornoRequestDTO;
import com.manager.app.financeiro.dto.RecebimentoDTOs;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.TextoUtils;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.usuario.Usuario;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

// recebimento, estorno de recebimento e recebimento em lote. Concorrência: bloqueio pessimista do título e depois do banco (sempre nessa ordem),
// para que dois recebimentos simultâneos nunca recebam o mesmo saldo duas vezes. Regras e cálculos em RecebimentoCalculo.
@Service
@RequiredArgsConstructor
public class ContaReceberRecebimentoService {

    static final int LOTE_MAXIMO = 200;

    private final ContaReceberService contaReceberService;
    private final ContaReceberRepository contaReceberRepository;
    private final ContaReceberRecebimentoRepository recebimentoRepository;
    private final ContaReceberEventoRepository eventoRepository;
    private final MovimentacaoBancoRepository movimentacaoRepository;
    private final BancoRepository bancoRepository;
    private final FormaPagamentoRepository formaPagamentoRepository;
    private final MovimentacaoBancoService movimentacaoService;
    private final ContaReceberMapper mapper;
    private final UsuarioAuditorAware auditor;
    private final PlatformTransactionManager transactionManager;
    private final com.manager.app.infinitepay.LinkPagamentoCicloVida linkCicloVida;
    private final ExcedenteAcertoService excedenteService;
    private final CreditoAplicacaoService creditoAplicacaoService;

    private record Aplicado(ContaReceberRecebimento recebimento, MovimentacaoBanco movimentacao, com.manager.app.financeiro.dto.ExcedenteDTOs.Resumo excedente) {
        Aplicado(ContaReceberRecebimento recebimento, MovimentacaoBanco movimentacao) {
            this(recebimento, movimentacao, null);
        }
    }

    // ---------- recebimento individual ----------

    @Transactional
    public RecebimentoDTOs.Resultado receber(Long tituloId, RecebimentoDTOs.Request r) {
        TextoUtils.validarTexto(r.observacao(), "A observação", 500);
        // desconto cobrindo principal + juros + multa (valor total zero): quitação com desconto total, sem banco, sem forma e sem movimentação
        if (RecebimentoCalculo.descontoTotal(r.valorPrincipal(), r.juros(), r.multa(), r.desconto())) return quitarComDescontoTotal(tituloId, r);
        if (r.bancoId() == null) throw new ItemInvalidoException("O banco é obrigatório.");
        if (r.formaPagamentoId() == null) throw new ItemInvalidoException("A forma de pagamento é obrigatória.");
        ContaReceber titulo = contaReceberService.buscarComLock(tituloId);
        // linkId opcional: o link deve ser do título e estar ativo; é marcado como pago na mesma transação do recebimento
        com.manager.app.infinitepay.ContaReceberLinkPagamento link = r.linkId() == null ? null : linkCicloVida.validarParaRecebimento(tituloId, r.linkId());
        Banco banco = bancoRepository.findByIdForUpdate(r.bancoId()).orElseThrow(() -> new ItemInvalidoException("O banco informado não foi encontrado."));
        FormaPagamento forma = formaPagamentoRepository.findById(r.formaPagamentoId())
                .orElseThrow(() -> new ItemInvalidoException("A forma de pagamento informada não foi encontrada."));
        // excedente só no recebimento MANUAL de título de pré-acerto (o link/baixa automática e os demais títulos continuam recusando valor acima do saldo)
        Aplicado a = aplicar(titulo, banco, forma, r.dataRecebimento(), r.valorPrincipal(), r.juros(), r.multa(), r.desconto(), r.observacao(), link,
                ContaReceberMapper.permiteExcedente(titulo), r.aceitaExcedente());
        return new RecebimentoDTOs.Resultado(mapper.recebimento(a.recebimento(), a.movimentacao().getId()), contaReceberService.detalhe(titulo), null, a.excedente());
    }

    // quitação do saldo inteiro só com desconto (origem DESCONTO): exige a permissão própria e o motivo; banco, forma e link são ignorados/recusados
    private RecebimentoDTOs.Resultado quitarComDescontoTotal(Long tituloId, RecebimentoDTOs.Request r) {
        exigirPermissaoDescontoTotal("CONTA_RECEBER_DESCONTO_TOTAL");
        if (r.linkId() != null) throw new ItemInvalidoException("O desconto total não pode ser registrado com link de pagamento.");
        if (r.dataRecebimento() == null) throw new ItemInvalidoException("A data do recebimento é obrigatória.");
        ContaReceber titulo = contaReceberService.buscarComLock(tituloId);
        Usuario usuario = auditor.getCurrentAuditor().orElse(null);
        ContaReceberRecebimento recebimento = recebimentoRepository.save(RecebimentoCalculo.quitarComDescontoTotal(titulo, r.dataRecebimento(), r.valorPrincipal(),
                r.juros(), r.multa(), r.desconto(), r.observacao(), LocalDate.now()));
        contaReceberRepository.save(titulo);
        registrar(titulo, "RECEBIMENTO_REGISTRADO", "Título quitado com desconto de " + MovimentacaoBancoService.moeda(recebimento.getDesconto()) + " em "
                + TextoUtils.data(recebimento.getDataRecebimento()) + " (sem entrada de dinheiro). Motivo: " + recebimento.getObservacao(), usuario);
        linkCicloVida.aoQuitar(titulo);
        excedenteService.sincronizarPorTitulo(titulo);
        return new RecebimentoDTOs.Resultado(mapper.recebimento(recebimento, null), contaReceberService.detalhe(titulo), null, null);
    }

    static void exigirPermissaoDescontoTotal(String permissao) {
        var autenticacao = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean permitido = autenticacao != null && autenticacao.getAuthorities().stream().anyMatch(a -> permissao.equals(a.getAuthority()));
        if (!permitido) throw new com.manager.app.security.AcessoNegadoException("Você não possui permissão para quitar com desconto total.", "exige " + permissao);
    }

    // recebimento no mesmo ato da geração do título (chamado dentro da transação de quem gerou): mesmas regras e mesmo bloqueio do recebimento normal
    @Transactional
    public com.manager.app.financeiro.dto.ContaReceberDetalheDTO.Recebimento receberNoAto(ContaReceber titulo, RecebimentoDTOs.Request r) {
        if (r.dataRecebimento() == null) throw new ItemInvalidoException("A data do recebimento é obrigatória.");
        if (r.valorPrincipal() == null) throw new ItemInvalidoException("O valor principal é obrigatório.");
        if (r.bancoId() == null) throw new ItemInvalidoException("O banco é obrigatório.");
        if (r.formaPagamentoId() == null) throw new ItemInvalidoException("A forma de pagamento é obrigatória.");
        TextoUtils.validarTexto(r.observacao(), "A observação", 500);
        Banco banco = bancoRepository.findByIdForUpdate(r.bancoId()).orElseThrow(() -> new ItemInvalidoException("O banco informado não foi encontrado."));
        FormaPagamento forma = formaPagamentoRepository.findById(r.formaPagamentoId())
                .orElseThrow(() -> new ItemInvalidoException("A forma de pagamento informada não foi encontrada."));
        Aplicado a = aplicar(titulo, banco, forma, r.dataRecebimento(), r.valorPrincipal(), r.juros(), r.multa(), r.desconto(), r.observacao());
        return mapper.recebimento(a.recebimento(), a.movimentacao().getId());
    }

    private Aplicado aplicar(ContaReceber titulo, Banco banco, FormaPagamento forma, LocalDate data, BigDecimal principal, BigDecimal juros,
                             BigDecimal multa, BigDecimal desconto, String observacao) {
        return aplicar(titulo, banco, forma, data, principal, juros, multa, desconto, observacao, null);
    }

    private Aplicado aplicar(ContaReceber titulo, Banco banco, FormaPagamento forma, LocalDate data, BigDecimal principal, BigDecimal juros,
                             BigDecimal multa, BigDecimal desconto, String observacao, com.manager.app.infinitepay.ContaReceberLinkPagamento link) {
        return aplicar(titulo, banco, forma, data, principal, juros, multa, desconto, observacao, link, false, null);
    }

    private Aplicado aplicar(ContaReceber titulo, Banco banco, FormaPagamento forma, LocalDate data, BigDecimal principal, BigDecimal juros,
                             BigDecimal multa, BigDecimal desconto, String observacao, com.manager.app.infinitepay.ContaReceberLinkPagamento link,
                             boolean permiteExcedente, Boolean aceitaExcedente) {
        Usuario usuario = auditor.getCurrentAuditor().orElse(null);
        RecebimentoCalculo.ResultadoRecebimento r = RecebimentoCalculo.receber(titulo, banco, forma, data, principal, juros, multa, desconto, observacao,
                usuario, LocalDate.now(), permiteExcedente, aceitaExcedente);
        ContaReceberRecebimento recebimento = recebimentoRepository.save(r.recebimento());
        MovimentacaoBanco mov = r.movimentacao();
        mov.setRecebimentoId(recebimento.getId());
        movimentacaoRepository.save(mov);
        contaReceberRepository.save(titulo);
        registrar(titulo, "RECEBIMENTO_REGISTRADO", "Recebimento de " + MovimentacaoBancoService.moeda(recebimento.getValorTotal()) + " em " + TextoUtils.data(data)
                + " (principal " + MovimentacaoBancoService.moeda(recebimento.getValorPrincipal()) + ", juros " + MovimentacaoBancoService.moeda(recebimento.getJuros())
                + ", multa " + MovimentacaoBancoService.moeda(recebimento.getMulta()) + ", desconto " + MovimentacaoBancoService.moeda(recebimento.getDesconto())
                + "), banco \"" + banco.getNome() + "\", forma \"" + forma.getNome() + "\".", usuario);
        // ciclo de vida dos links: primeiro o link usado na baixa (e os demais ficam NAO_UTILIZAR); depois, se o título foi quitado, encerra os que sobraram
        if (link != null) linkCicloVida.marcarPago(link, recebimento.getId(), "Recebimento registrado com o link.");
        linkCicloVida.aoQuitar(titulo);
        excedenteService.sincronizarPorTitulo(titulo);
        com.manager.app.financeiro.dto.ExcedenteDTOs.Resumo excedente = null;
        if (r.excedente().signum() > 0) {
            excedente = excedenteService.criarDoRecebimento(titulo, recebimento, r.excedente());
            registrar(titulo, "EXCEDENTE_GERADO", "Valor pago acima do saldo em aberto: " + MovimentacaoBancoService.moeda(r.excedente())
                    + " registrados como excedente do pré-acerto (nº " + excedente.id() + "), a destinar como crédito ou devolução.", usuario);
        }
        return new Aplicado(recebimento, mov, excedente);
    }

    // baixa automática pelo link de pagamento (webhook confirmado pelo payment_check). O título já vem bloqueado de quem chama. SEM usuário (createdBy nulo):
    // quem chama roda em contexto sem autenticação. Entra no caixa como recebimento de banco (origem INFINITEPAY); a taxa do cliente é só informativa.
    @Transactional
    public ContaReceberRecebimento receberAutomatico(ContaReceber titulo, Long bancoId, FormaPagamento forma, LocalDate data, BigDecimal principal,
                                                     BigDecimal taxaCliente, String observacao, com.manager.app.infinitepay.ContaReceberLinkPagamento link,
                                                     String transactionNsu) {
        return receberAutomaticoComDesconto(titulo, bancoId, forma, data, principal, taxaCliente, null, observacao, link, transactionNsu);
    }

    // baixa automática de pagamento com o desconto de PIX/cartão do link: principal integral, desconto = diferença; o caixa recebe o valor realmente pago
    public ContaReceberRecebimento receberAutomaticoComDesconto(ContaReceber titulo, Long bancoId, FormaPagamento forma, LocalDate data, BigDecimal principal,
                                                                BigDecimal taxaCliente, BigDecimal desconto, String observacao,
                                                                com.manager.app.infinitepay.ContaReceberLinkPagamento link, String transactionNsu) {
        return receberAutomaticoComposto(titulo, bancoId, forma, data, principal, null, null, desconto, taxaCliente, observacao, link, transactionNsu);
    }

    // composição gravada no link (principal, juros, multa, desconto): só o principal abate o título
    @Transactional
    public ContaReceberRecebimento receberAutomaticoComposto(ContaReceber titulo, Long bancoId, FormaPagamento forma, LocalDate data, BigDecimal principal,
                                                             BigDecimal juros, BigDecimal multa, BigDecimal desconto, BigDecimal taxaCliente, String observacao,
                                                             com.manager.app.infinitepay.ContaReceberLinkPagamento link, String transactionNsu) {
        Banco banco = bancoRepository.findByIdForUpdate(bancoId).orElseThrow(() -> new ItemInvalidoException("O banco de destino do link não foi encontrado."));
        RecebimentoCalculo.ResultadoRecebimento r = RecebimentoCalculo.receber(titulo, banco, forma, data, principal, juros, multa,
                desconto != null && desconto.signum() > 0 ? desconto : null, observacao, null, LocalDate.now());
        ContaReceberRecebimento rec = r.recebimento();
        rec.setOrigem(ContaReceberRecebimento.Origem.INFINITEPAY);
        rec.setValorTaxaCliente(taxaCliente == null ? BigDecimal.ZERO : CalculoFinanceiro.arredondar(taxaCliente));
        rec.setLinkId(link.getId());
        rec.setTransactionNsu(transactionNsu);
        rec = recebimentoRepository.save(rec);
        MovimentacaoBanco mov = r.movimentacao();
        mov.setRecebimentoId(rec.getId());
        movimentacaoRepository.save(mov);
        contaReceberRepository.save(titulo);
        registrar(titulo, "RECEBIMENTO_REGISTRADO", "Recebimento AUTOMÁTICO (InfinitePay) de " + MovimentacaoBancoService.moeda(rec.getValorTotal()) + " em " + TextoUtils.data(data)
                + ", banco \"" + banco.getNome() + "\", forma \"" + forma.getNome() + "\"."
                + (rec.getValorTaxaCliente().signum() > 0 ? " Taxa paga pelo cliente: " + MovimentacaoBancoService.moeda(rec.getValorTaxaCliente()) + " (fora do caixa)." : ""), null);
        linkCicloVida.marcarPagoAutomatico(link, rec.getId(), transactionNsu);
        linkCicloVida.aoQuitar(titulo);
        excedenteService.sincronizarPorTitulo(titulo);
        return rec;
    }

    // ---------- estorno ----------

    @Transactional
    public RecebimentoDTOs.Resultado estornar(Long recebimentoId, EstornoRequestDTO request) {
        String motivo = CalculoFinanceiro.validarMotivo(request == null ? null : request.motivo());
        Long tituloId = recebimentoRepository.findContaReceberIdById(recebimentoId).orElseThrow(() -> new ObjetoNaoEncontradoException("Recebimento não encontrado."));
        ContaReceber titulo = contaReceberService.buscarComLock(tituloId);
        boolean credito = recebimentoRepository.findById(recebimentoId).map(ContaReceberRecebimento::isCredito).orElse(false);
        if (credito) {
            // estorno de aplicação de crédito: exige também a permissão do crédito; trava os lotes antes do excedente (ordem título -> lotes -> excedente)
            exigirAutoridadeCredito();
            creditoAplicacaoService.travarLotes(titulo.getCliente().getId());
        }
        excedenteService.bloquearSeDestinado(titulo, "estornar o recebimento");
        ContaReceberRecebimento recebimento = recebimentoRepository.findByIdForUpdate(recebimentoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Recebimento não encontrado."));
        if (recebimento.isEstornada()) throw new ItemInvalidoException("Este recebimento já foi estornado.");
        if (recebimento.isDesconto()) {
            // estorno da quitação com desconto total: sem movimentação bancária; reabre o saldo do título
            Usuario autor = auditor.getCurrentAuditor().orElse(null);
            RecebimentoCalculo.estornarSemBanco(recebimento, motivo, autor, LocalDateTime.now());
            recebimentoRepository.save(recebimento);
            contaReceberRepository.save(titulo);
            registrar(titulo, "RECEBIMENTO_ESTORNADO", "Estorno da quitação com desconto total (recebimento nº " + recebimento.getId() + ", desconto de "
                    + MovimentacaoBancoService.moeda(recebimento.getDesconto()) + "), realizada em " + TextoUtils.data(recebimento.getDataRecebimento()) + ". Motivo: " + motivo, autor);
            excedenteService.sincronizarPorTitulo(titulo);
            return new RecebimentoDTOs.Resultado(mapper.recebimento(recebimento, null), contaReceberService.detalhe(titulo), null);
        }
        if (credito) {
            Usuario autor = auditor.getCurrentAuditor().orElse(null);
            creditoAplicacaoService.estornar(recebimento, motivo, autor);
            recebimentoRepository.save(recebimento);
            contaReceberRepository.save(titulo);
            registrar(titulo, "CREDITO_ESTORNADO", "Estorno da aplicação de crédito (recebimento nº " + recebimento.getId() + ") no valor de "
                    + MovimentacaoBancoService.moeda(recebimento.getValorPrincipal()) + ", devolvido ao crédito do cliente. Motivo: " + motivo, autor);
            excedenteService.sincronizarPorTitulo(titulo);
            return new RecebimentoDTOs.Resultado(mapper.recebimento(recebimento, null), contaReceberService.detalhe(titulo), null);
        }
        // excedente do pré-acerto gerado por este recebimento: A_DESTINAR é cancelado junto; já destinado bloqueia o estorno
        excedenteService.cancelarDoRecebimento(recebimentoId, motivo);
        MovimentacaoBanco original = movimentacaoRepository.findByRecebimentoIdAndOrigem(recebimentoId, OrigemMovimentacao.RECEBIMENTO_CONTA_RECEBER).stream().findFirst()
                .orElseThrow(() -> new ItemInvalidoException("A movimentação bancária deste recebimento não foi localizada."));
        Banco banco = bancoRepository.findByIdForUpdate(original.getBanco().getId()).orElseThrow();

        Usuario usuario = auditor.getCurrentAuditor().orElse(null);
        MovimentacaoBanco inversa = RecebimentoCalculo.estornar(recebimento, original, motivo, usuario, LocalDate.now(), LocalDateTime.now());
        movimentacaoRepository.save(inversa);
        recebimentoRepository.save(recebimento);
        contaReceberRepository.save(titulo);
        registrar(titulo, "RECEBIMENTO_ESTORNADO", "Estorno do recebimento nº " + recebimento.getId() + " no valor total de " + MovimentacaoBancoService.moeda(recebimento.getValorTotal())
                + " (principal " + MovimentacaoBancoService.moeda(recebimento.getValorPrincipal()) + "), realizado em " + TextoUtils.data(recebimento.getDataRecebimento())
                + ". Motivo: " + motivo, usuario);
        excedenteService.sincronizarPorTitulo(titulo);
        return new RecebimentoDTOs.Resultado(mapper.recebimento(recebimento, original.getId()), contaReceberService.detalhe(titulo),
                movimentacaoService.avisoSaldoNegativo(List.of(banco)));
    }

    // ---------- recebimento em lote ----------

    // recebe o saldo integral de cada título, cada um em transação própria; um título recusado nunca derruba o lote
    public RecebimentoDTOs.ResultadoLote receberLote(RecebimentoDTOs.Lote r) {
        if (r == null || r.ids() == null || r.ids().isEmpty()) throw new ItemInvalidoException("Selecione ao menos um título.");
        if (r.ids().stream().anyMatch(Objects::isNull)) throw new ItemInvalidoException("A lista de títulos contém um identificador inválido.");
        if (r.ids().size() > LOTE_MAXIMO) throw new ItemInvalidoException("O recebimento em lote aceita no máximo " + LOTE_MAXIMO + " títulos.");
        if (r.dataRecebimento() == null) throw new ItemInvalidoException("A data do recebimento é obrigatória.");
        if (r.bancoId() == null) throw new ItemInvalidoException("O banco é obrigatório.");
        if (r.formaPagamentoId() == null) throw new ItemInvalidoException("A forma de pagamento é obrigatória.");
        TextoUtils.validarTexto(r.observacao(), "A observação", 500);
        CalculoFinanceiro.validarDataNaoFutura(r.dataRecebimento(), LocalDate.now());
        Banco bancoInicial = bancoRepository.findById(r.bancoId()).orElseThrow(() -> new ItemInvalidoException("O banco informado não foi encontrado."));
        CalculoFinanceiro.validarBancoAtivo(bancoInicial);
        FormaPagamento formaInicial = formaPagamentoRepository.findById(r.formaPagamentoId())
                .orElseThrow(() -> new ItemInvalidoException("A forma de pagamento informada não foi encontrada."));
        if (!formaInicial.isAtivo()) throw new ItemInvalidoException("A forma de pagamento \"" + formaInicial.getNome() + "\" está desativada.");

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        List<RecebimentoDTOs.ItemLote> itens = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA);
        int recebidos = 0;
        for (Long id : new LinkedHashSet<>(r.ids())) {
            try {
                RecebimentoDTOs.ItemLote item = tx.execute(status -> receberIntegral(id, r));
                itens.add(item);
                recebidos++;
                total = total.add(item.valorRecebido());
            } catch (ItemInvalidoException | ObjetoNaoEncontradoException e) {
                itens.add(new RecebimentoDTOs.ItemLote(id, numeroOuNulo(id), false, null, null, null, null, e.getMessage()));
            }
        }
        return new RecebimentoDTOs.ResultadoLote(recebidos, itens.size() - recebidos, total, itens);
    }

    private RecebimentoDTOs.ItemLote receberIntegral(Long id, RecebimentoDTOs.Lote r) {
        ContaReceber titulo = contaReceberService.buscarComLock(id);
        Banco banco = bancoRepository.findByIdForUpdate(r.bancoId()).orElseThrow(() -> new ItemInvalidoException("O banco informado não foi encontrado."));
        FormaPagamento forma = formaPagamentoRepository.findById(r.formaPagamentoId())
                .orElseThrow(() -> new ItemInvalidoException("A forma de pagamento informada não foi encontrada."));
        BigDecimal saldo = RecebimentoCalculo.saldoIntegral(titulo);
        // aplica o que resta dos previstos do título (zero quando não há)
        TotaisRecebimento aplicado = titulo.encargosPrevistos().vazio() ? TotaisRecebimento.ZERO
                : recebimentoRepository.totaisPorTitulo(List.of(id)).stream().findFirst().orElse(TotaisRecebimento.ZERO);
        EncargosPrevistos.Restante resto = titulo.encargosPrevistos().restante(aplicado.juros(), aplicado.multa(), aplicado.desconto(), saldo);
        Aplicado a = aplicar(titulo, banco, forma, r.dataRecebimento(), saldo, resto.juros(), resto.multa(), resto.desconto(), r.observacao());
        return new RecebimentoDTOs.ItemLote(id, titulo.getNumero(), true, a.recebimento().getId(), a.recebimento().getValorTotal(),
                ContaReceberCalculo.valorAberto(titulo.getSituacao(), titulo.getValor(), titulo.getValorRecebido()), titulo.getSituacao().name(), null);
    }

    private static void exigirAutoridadeCredito() {
        var autenticacao = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean permitido = autenticacao != null && autenticacao.getAuthorities().stream().anyMatch(a -> "CREDITO_CLIENTE_APLICAR".equals(a.getAuthority()));
        if (!permitido) throw new com.manager.app.security.AcessoNegadoException(com.manager.app.security.MensagensAcesso.exigindo("estornar a aplicação de crédito", "CREDITO_CLIENTE_APLICAR"), "exige CREDITO_CLIENTE_APLICAR");
    }

    private Long numeroOuNulo(Long id) {
        return contaReceberRepository.findById(id).map(ContaReceber::getNumero).orElse(null);
    }

    private void registrar(ContaReceber titulo, String evento, String detalhe, Usuario usuario) {
        ContaReceberEvento e = new ContaReceberEvento();
        e.setContaReceber(titulo);
        e.setEvento(evento);
        e.setDetalhe(detalhe != null && detalhe.length() > 2000 ? detalhe.substring(0, 2000) : detalhe);
        e.setUsuario(usuario);
        e.setDataHora(LocalDateTime.now());
        eventoRepository.save(e);
    }
}
