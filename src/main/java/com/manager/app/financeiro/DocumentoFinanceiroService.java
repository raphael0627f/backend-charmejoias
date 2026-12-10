package com.manager.app.financeiro;

import com.manager.app.acertoconsignacao.AcertoConsignacao;
import com.manager.app.acertoconsignacao.AcertoConsignacaoRepository;
import com.manager.app.cliente.Cliente;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoRepository;
import com.manager.app.financeiro.DocumentoFinanceiroCalculo.Tipo;
import com.manager.app.financeiro.dto.ContaReceberDetalheDTO;
import com.manager.app.financeiro.dto.ContaReceberRequestDTO;
import com.manager.app.financeiro.dto.ContaReceberResumoDTO;
import com.manager.app.financeiro.dto.DocumentoFinanceiroDTOs;
import com.manager.app.financeiro.dto.ExcedenteDTOs;
import com.manager.app.preacerto.PreAcertoConsignacao;
import com.manager.app.preacerto.PreAcertoConsignacaoProdutoRepository;
import com.manager.app.preacerto.PreAcertoConsignacaoRepository;
import com.manager.app.preacerto.PreAcertoConsignacaoTotaisProjecao;
import com.manager.app.shared.TextoUtils;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// resumo financeiro (valor, titulado, saldo) e geração de títulos a receber a partir do pré-acerto e do acerto de consignação.
// Concorrência: ordem fixa de bloqueios consignação -> documento -> títulos ativos da consignação -> banco (recebimento), de modo que duas gerações,
// uma geração e uma edição do pré-acerto ou uma geração e o cancelamento de um título nunca produzam divergência.
@Service
@RequiredArgsConstructor
public class DocumentoFinanceiroService {

    static final String CATEGORIA_GRUPO = "Vendas";
    static final String CATEGORIA_SUBGRUPO = "Consignação";

    private final ExcedenteAcertoService excedenteService;
    private final AjustePreAcertoService ajustePreAcertoService;
    private final PreAcertoConsignacaoRepository preAcertoRepository;
    private final PreAcertoConsignacaoProdutoRepository preAcertoProdutoRepository;
    private final AcertoConsignacaoRepository acertoRepository;
    private final ConsignacaoRepository consignacaoRepository;
    private final ContaReceberRepository contaReceberRepository;
    private final CategoriaReceitaRepository categoriaRepository;
    private final ContaReceberService contaReceberService;
    private final ContaReceberRecebimentoService recebimentoService;
    private final ContaReceberMapper mapper;
    private final com.manager.app.infinitepay.ContaReceberLinkPagamentoRepository linkRepository;
    private final ContaReceberRecebimentoRepository recebimentoRepository;
    private final DocumentoValoresService documentoValores;

    // documento carregado com tudo o que o resumo precisa
    private record Documento(Tipo tipo, Long id, Consignacao consignacao, Cliente cliente, BigDecimal valor, boolean confirmado,
                             PreAcertoConsignacao preAcerto, AcertoConsignacao acerto, boolean acertoSemValor) {
    }

    // ---------- consulta ----------

    @Transactional(readOnly = true)
    public DocumentoFinanceiroDTOs.Resumo resumoPreAcerto(Long id) {
        return resumo(carregarPreAcerto(id));
    }

    @Transactional(readOnly = true)
    public DocumentoFinanceiroDTOs.Resumo resumoAcerto(Long id) {
        return resumo(carregarAcerto(id));
    }

    private Documento carregarPreAcerto(Long id) {
        PreAcertoConsignacao p = preAcertoRepository.findById(id)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pré-acerto de consignação não encontrado. Id: " + id));
        return documentoDe(p);
    }

    private Documento documentoDe(PreAcertoConsignacao p) {
        BigDecimal soma = preAcertoProdutoRepository.buscarTotais(List.of(p.getId())).stream().findFirst()
                .map(PreAcertoConsignacaoTotaisProjecao::getValorTotal).orElse(BigDecimal.ZERO);
        // acerto confirmado da mesma consignação: o pré-acerto não gera título novo; com acerto de valor zero o motivo é outro
        java.util.Optional<AcertoConsignacao> confirmado = p.getConsignacao() == null ? java.util.Optional.empty()
                : acertoRepository.findByConsignacaoId(p.getConsignacao().getId()).filter(a -> Boolean.TRUE.equals(a.getConfirmado()));
        boolean semValor = confirmado.map(a -> CalculoFinanceiro.arredondar(a.getValorTotalComDesconto()).signum() <= 0).orElse(false);
        return new Documento(Tipo.PRE_ACERTO, p.getId(), p.getConsignacao(), p.getCliente(),
                DocumentoFinanceiroCalculo.valorPreAcerto(soma, p.getDesconto()), confirmado.isPresent(), p, null, semValor);
    }

    static BigDecimal emAberto(ContaReceber t, TotaisRecebimento pago) {
        return t.encargosPrevistos().restante(pago.juros(), pago.multa(), pago.desconto(),
                ContaReceberCalculo.valorAberto(t.getSituacao(), t.getValor(), t.getValorRecebido())).total();
    }

    private Documento carregarAcerto(Long id) {
        AcertoConsignacao a = acertoRepository.findById(id)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Acerto de consignação não encontrado. Id: " + id));
        return documentoDe(a);
    }

    private Documento documentoDe(AcertoConsignacao a) {
        return new Documento(Tipo.ACERTO, a.getId(), a.getConsignacao(), a.getConsignacao().getCliente(),
                CalculoFinanceiro.arredondar(a.getValorTotalComDesconto()), Boolean.TRUE.equals(a.getConfirmado()), null, a, false);
    }

    private DocumentoFinanceiroDTOs.Resumo resumo(Documento d) {
        return resumo(d, ativosDe(d));
    }

    // ativosDaConsignacao: títulos não cancelados de toda a consignação (no pré-acerto só os próprios entram no saldo)
    private DocumentoFinanceiroDTOs.Resumo resumo(Documento d, List<ContaReceber> ativosDaConsignacao) {
        boolean preAcerto = d.tipo() == Tipo.PRE_ACERTO;
        List<ContaReceber> proprios = preAcerto ? contaReceberRepository.findByPreAcertoIdOrderByIdAsc(d.id())
                : contaReceberRepository.findByAcertoIdOrderByIdAsc(d.id());
        List<ContaReceber> consideradosNoSaldo = preAcerto
                ? ativosDaConsignacao.stream().filter(t -> t.getPreAcerto() != null && t.getPreAcerto().getId().equals(d.id())).toList()
                : ativosDaConsignacao;
        BigDecimal titulado = soma(consideradosNoSaldo, false);
        BigDecimal recebido = soma(consideradosNoSaldo, true);
        BigDecimal tituladoPreAcerto = preAcerto ? null
                : soma(ativosDaConsignacao.stream().filter(t -> t.getPreAcerto() != null).toList(), false);
        boolean tituloProprioAtivo = proprios.stream().anyMatch(t -> t.getSituacao() != SituacaoContaReceber.CANCELADO);
        boolean tituloDoAcertoAtivo = ativosDaConsignacao.stream().anyMatch(t -> t.getAcerto() != null);
        DocumentoFinanceiroCalculo.Saldo saldo = DocumentoFinanceiroCalculo.saldo(d.valor(), titulado);
        Cliente cliente = d.cliente();
        String motivo = DocumentoFinanceiroCalculo.motivoBloqueio(new DocumentoFinanceiroCalculo.Situacao(d.tipo(), d.consignacao() != null,
                d.confirmado(), cliente != null && cliente.isAtivo(), cliente == null ? null : cliente.getNome(), d.valor(), tituloProprioAtivo,
                tituloDoAcertoAtivo, saldo, d.acertoSemValor()));
        boolean bloqueadoParaEdicao = preAcerto ? tituloProprioAtivo : (d.confirmado() || tituloProprioAtivo);
        // baixa automática pelo link (InfinitePay): link automático ativo (habilita "Verificar pagamento") e taxa paga pelo cliente (informativa, fora do valor recebido)
        List<Long> idsProprios = proprios.stream().map(ContaReceber::getId).toList();
        java.util.Set<Long> comLinkAtivo = idsProprios.isEmpty() ? java.util.Set.of() : new java.util.HashSet<>(linkRepository.findTitulosComLinkAutomaticoAtivo(idsProprios));
        java.util.Map<Long, BigDecimal> taxaPorTitulo = new java.util.HashMap<>();
        if (!idsProprios.isEmpty()) {
            for (Object[] linha : recebimentoRepository.resumoPagoPeloLink(idsProprios)) taxaPorTitulo.put((Long) linha[0], (BigDecimal) linha[1]);
        }
        // "valor realmente pago" (principal + juros + multa - desconto, recebimentos não estornados; crédito do cliente conta) de todos os títulos da consignação
        List<ContaReceber> todosDaConsignacao = d.consignacao() != null ? contaReceberRepository.findTodosDaConsignacao(d.consignacao().getId()) : proprios;
        java.util.Set<Long> idsConsignacao = todosDaConsignacao.stream().map(ContaReceber::getId).collect(java.util.stream.Collectors.toSet());
        java.util.Set<Long> idsTodos = new java.util.HashSet<>(idsConsignacao);
        idsTodos.addAll(idsProprios);
        java.util.Map<Long, TotaisRecebimento> pagos = new java.util.HashMap<>();
        if (!idsTodos.isEmpty()) recebimentoRepository.totaisPorTitulo(idsTodos).forEach(t -> pagos.put(t.tituloId(), t));
        List<DocumentoFinanceiroDTOs.Titulo> titulos = proprios.stream().map(t -> new DocumentoFinanceiroDTOs.Titulo(t.getId(), t.getNumero(),
                t.getParcelaNumero(), t.getParcelaTotal(), CalculoFinanceiro.arredondar(t.getValor()), t.getVencimento(), t.getSituacao(),
                CalculoFinanceiro.arredondar(t.getValorRecebido()), comLinkAtivo.contains(t.getId()),
                CalculoFinanceiro.arredondar(taxaPorTitulo.getOrDefault(t.getId(), BigDecimal.ZERO)), taxaPorTitulo.containsKey(t.getId()),
                CalculoFinanceiro.arredondar(TotaisRecebimento.de(pagos, t.getId()).total()), CalculoFinanceiro.arredondar(TotaisRecebimento.de(pagos, t.getId()).credito()), emAberto(t, TotaisRecebimento.de(pagos, t.getId())))).toList();
        BigDecimal pagoDocumento = BigDecimal.ZERO;
        BigDecimal creditoDocumento = BigDecimal.ZERO;
        for (ContaReceber t : consideradosNoSaldo) {
            pagoDocumento = pagoDocumento.add(TotaisRecebimento.de(pagos, t.getId()).total());
            creditoDocumento = creditoDocumento.add(TotaisRecebimento.de(pagos, t.getId()).credito());
        }
        DocumentoValoresService.Valores valores = preAcerto ? documentoValores.doPreAcerto(d.preAcerto()) : documentoValores.doAcerto(d.acerto());
        java.util.Set<Long> idsDoDocumento = new java.util.HashSet<>(idsProprios);
        java.util.Set<Long> comLinkConsignacao = idsConsignacao.isEmpty() ? java.util.Set.of()
                : new java.util.HashSet<>(linkRepository.findTitulosComLinkAutomaticoAtivo(idsConsignacao.stream().toList()));
        java.util.Map<Long, BigDecimal> taxaConsignacao = new java.util.HashMap<>();
        if (!idsConsignacao.isEmpty()) {
            for (Object[] linha : recebimentoRepository.resumoPagoPeloLink(idsConsignacao)) taxaConsignacao.put((Long) linha[0], (BigDecimal) linha[1]);
        }
        List<DocumentoFinanceiroDTOs.TituloConsignacao> titulosConsignacao = todosDaConsignacao.stream().map(t -> {
            TotaisRecebimento pg = TotaisRecebimento.de(pagos, t.getId());
            boolean cancelado = t.getSituacao() == SituacaoContaReceber.CANCELADO;
            DocumentoFinanceiroDTOs.Origem origem = t.getAcerto() != null ? new DocumentoFinanceiroDTOs.Origem("ACERTO", t.getAcerto().getId(), t.getAcerto().getId())
                    : t.getPreAcerto() != null ? new DocumentoFinanceiroDTOs.Origem("PRE_ACERTO", t.getPreAcerto().getId(), t.getPreAcerto().getId())
                    : new DocumentoFinanceiroDTOs.Origem("OUTRO", null, null);
            return new DocumentoFinanceiroDTOs.TituloConsignacao(t.getId(), t.getNumero(), t.getDescricao(), t.getParcelaNumero(), t.getParcelaTotal(),
                    CalculoFinanceiro.arredondar(t.getValor()), t.getVencimento(), t.getSituacao(), cancelado, idsDoDocumento.contains(t.getId()), origem,
                    CalculoFinanceiro.arredondar(t.getValorRecebido()), CalculoFinanceiro.arredondar(pg.total()), CalculoFinanceiro.arredondar(pg.credito()),
                    CalculoFinanceiro.arredondar(taxaConsignacao.getOrDefault(t.getId(), BigDecimal.ZERO)), comLinkConsignacao.contains(t.getId()),
                    taxaConsignacao.containsKey(t.getId()), emAberto(t, pg));
        }).toList();
        DocumentoFinanceiroDTOs.TotalConsignacao totalConsignacao = totalConsignacao(todosDaConsignacao, pagos, taxaConsignacao);
        BigDecimal taxaTotal = CalculoFinanceiro.arredondar(taxaPorTitulo.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        // acerto com excedente persistido: a destinar -> orienta a destinar; já destinado -> sem aviso; sem excedente persistido mantém o aviso de titulado acima do valor
        ExcedenteDTOs.Resumo excedenteAcerto = preAcerto ? null : excedenteService.resumoDoAcerto(d.id());
        // no acerto, os excedentes pendentes dos títulos do pré-acerto da mesma consignação (as ações de destino são as mesmas, por id do excedente)
        List<ExcedenteDTOs.Resumo> excedentesPreAcerto = preAcerto ? excedenteService.resumosDoPreAcerto(d.id())
                : d.consignacao() == null ? List.of() : excedenteService.resumosDoPreAcertoDaConsignacao(d.consignacao().getId());
        ExcedenteDTOs.Resumo preADestinar = excedentesPreAcerto.stream().filter(x -> "A_DESTINAR".equals(x.situacao())).findFirst().orElse(null);
        String aviso = preADestinar != null && (excedenteAcerto == null || !"A_DESTINAR".equals(excedenteAcerto.situacao()))
                ? "O pré-acerto possui excedente a destinar de " + MovimentacaoBancoService.moeda(excedentesPreAcerto.stream().filter(x -> "A_DESTINAR".equals(x.situacao()))
                        .map(ExcedenteDTOs.Resumo::valor).reduce(BigDecimal.ZERO, BigDecimal::add)) + ": gere crédito ou devolução."
                : excedenteAcerto == null ? DocumentoFinanceiroCalculo.aviso(d.tipo(), saldo)
                : ("A_DESTINAR".equals(excedenteAcerto.situacao()) ? DocumentoFinanceiroCalculo.avisoExcedenteADestinar(excedenteAcerto.valor()) : null);
        return new DocumentoFinanceiroDTOs.Resumo(d.tipo().name(), d.id(), d.consignacao() == null ? null : d.consignacao().getId(),
                cliente == null ? null : cliente.getCodigo(), cliente == null ? null : cliente.getNome(), d.valor(), titulado, recebido, saldo.saldoATitular(), saldo.excedente(),
                DocumentoFinanceiroCalculo.excedenteRecebido(d.valor(), recebido), tituladoPreAcerto, tituloProprioAtivo, bloqueadoParaEdicao,
                motivo == null, motivo, aviso, titulos,
                excedenteAcerto,
                preAcerto || d.confirmado() ? null : ajustePreAcertoService.ajusteProposto(ativosDaConsignacao, d.valor()),
                !comLinkAtivo.isEmpty(), taxaTotal, !taxaPorTitulo.isEmpty(),
                CalculoFinanceiro.arredondar(pagoDocumento), CalculoFinanceiro.arredondar(creditoDocumento), creditoDocumento.signum() > 0,
                valores.valorVendido(), valores.valorComissao(), valores.valorAPagar(), titulosConsignacao, totalConsignacao, excedentesPreAcerto);
    }

    // soma da consignação inteira (todos os documentos); cancelados contam só na quantidade
    static DocumentoFinanceiroDTOs.TotalConsignacao totalConsignacao(List<ContaReceber> todos, java.util.Map<Long, TotaisRecebimento> pagos,
                                                                     java.util.Map<Long, BigDecimal> taxa) {
        int cancelados = 0;
        BigDecimal titulado = BigDecimal.ZERO;
        BigDecimal recebido = BigDecimal.ZERO;
        BigDecimal pago = BigDecimal.ZERO;
        BigDecimal credito = BigDecimal.ZERO;
        BigDecimal taxaCliente = BigDecimal.ZERO;
        BigDecimal aberto = BigDecimal.ZERO;
        for (ContaReceber t : todos) {
            if (t.getSituacao() == SituacaoContaReceber.CANCELADO) {
                cancelados++;
                continue;
            }
            TotaisRecebimento pg = TotaisRecebimento.de(pagos, t.getId());
            titulado = titulado.add(CalculoFinanceiro.arredondar(t.getValor()));
            recebido = recebido.add(CalculoFinanceiro.arredondar(t.getValorRecebido()));
            pago = pago.add(pg.total());
            credito = credito.add(pg.credito());
            taxaCliente = taxaCliente.add(taxa.getOrDefault(t.getId(), BigDecimal.ZERO));
            aberto = aberto.add(ContaReceberCalculo.valorAberto(t.getSituacao(), t.getValor(), t.getValorRecebido()));
        }
        return new DocumentoFinanceiroDTOs.TotalConsignacao(todos.size(), cancelados, CalculoFinanceiro.arredondar(titulado), CalculoFinanceiro.arredondar(recebido),
                CalculoFinanceiro.arredondar(pago), CalculoFinanceiro.arredondar(credito), CalculoFinanceiro.arredondar(taxaCliente), CalculoFinanceiro.arredondar(aberto));
    }

    // títulos não cancelados do documento: os da consignação inteira ou, no pré-acerto sem consignação, apenas os do próprio pré-acerto
    private List<ContaReceber> ativosDe(Documento d) {
        if (d.consignacao() != null) return contaReceberRepository.findAtivosDaConsignacao(d.consignacao().getId());
        return contaReceberRepository.findByPreAcertoIdOrderByIdAsc(d.id()).stream().filter(t -> t.getSituacao() != SituacaoContaReceber.CANCELADO).toList();
    }

    private static BigDecimal soma(List<ContaReceber> titulos, boolean recebido) {
        BigDecimal total = BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA);
        for (ContaReceber t : titulos) total = total.add(CalculoFinanceiro.arredondar(recebido ? t.getValorRecebido() : t.getValor()));
        return total;
    }

    // ---------- geração ----------

    @Transactional
    public DocumentoFinanceiroDTOs.GerarResposta gerarDoPreAcerto(Long id, DocumentoFinanceiroDTOs.GerarRequest r) {
        List<Long> consignacaoIds = preAcertoRepository.consignacaoIdDe(id);
        if (consignacaoIds.isEmpty()) throw new ObjetoNaoEncontradoException("Pré-acerto de consignação não encontrado. Id: " + id);
        Long consignacaoId = consignacaoIds.get(0);
        if (consignacaoId != null) bloquearConsignacao(consignacaoId);
        PreAcertoConsignacao p = preAcertoRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pré-acerto de consignação não encontrado. Id: " + id));
        return gerar(documentoDe(p), r);
    }

    @Transactional
    public DocumentoFinanceiroDTOs.GerarResposta gerarDoAcerto(Long id, DocumentoFinanceiroDTOs.GerarRequest r) {
        List<Long> consignacaoIds = acertoRepository.consignacaoIdDe(id);
        if (consignacaoIds.isEmpty()) throw new ObjetoNaoEncontradoException("Acerto de consignação não encontrado. Id: " + id);
        bloquearConsignacao(consignacaoIds.get(0));
        AcertoConsignacao a = acertoRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Acerto de consignação não encontrado. Id: " + id));
        return gerar(documentoDe(a), r);
    }

    // chamado na confirmação do acerto, na mesma transação: com valor exatamente 0,00 e sem título ativo de pré-acerto ou do acerto na consignação,
    // registra o título zerado já quitado (um por acerto). O bloqueio da consignação deve ter sido obtido antes pelo chamador (mesma ordem de gerarDoAcerto).
    @Transactional
    public java.util.Optional<ContaReceber> gerarTituloZeradoDoAcerto(AcertoConsignacao a) {
        BigDecimal valor = CalculoFinanceiro.arredondar(a.getValorTotalComDesconto());
        if (valor.signum() != 0) return java.util.Optional.empty();
        List<ContaReceber> ativos = contaReceberRepository.findAtivosDaConsignacaoForUpdate(a.getConsignacao().getId());
        boolean temTitulo = ativos.stream().anyMatch(t -> t.getPreAcerto() != null || t.getAcerto() != null);
        if (!DocumentoFinanceiroCalculo.geraTituloZerado(valor, temTitulo)) return java.util.Optional.empty();
        CategoriaReceita categoria = categoriaRepository.findFirstByNomeIgnoreCaseAndPaiNomeIgnoreCase(CATEGORIA_SUBGRUPO, CATEGORIA_GRUPO)
                .orElseThrow(() -> new ItemInvalidoException("A categoria de receita \"" + CATEGORIA_GRUPO + " > " + CATEGORIA_SUBGRUPO + "\" não foi encontrada."));
        String descricao = DocumentoFinanceiroCalculo.descricaoAutomatica(Tipo.ACERTO, a.getConsignacao().getId(), a.getId());
        return java.util.Optional.of(contaReceberService.criarTituloZeradoDoAcerto(a.getConsignacao().getCliente(), a.getConsignacao(), a, categoria, descricao, LocalDate.now()));
    }

    private void bloquearConsignacao(Long consignacaoId) {
        consignacaoRepository.findByIdForUpdate(consignacaoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Consignação não encontrada. Id: " + consignacaoId));
    }

    private DocumentoFinanceiroDTOs.GerarResposta gerar(Documento d, DocumentoFinanceiroDTOs.GerarRequest pedido) {
        DocumentoFinanceiroDTOs.GerarRequest r = pedido == null
                ? new DocumentoFinanceiroDTOs.GerarRequest(null, null, null, null, null, null, null, null, null, null) : pedido;
        int parcelas = r.quantidadeParcelas() == null ? 1 : r.quantidadeParcelas();
        if (parcelas < 1) throw new ItemInvalidoException("A quantidade de parcelas deve ser no mínimo 1.");
        if (parcelas > 1 && r.recebimento() != null) {
            throw new ItemInvalidoException("O recebimento no mesmo ato só é permitido para título simples. A baixa das parcelas é feita na tela do título.");
        }
        TextoUtils.validarTexto(r.descricao(), "A descrição", 200);

        // títulos ativos da consignação bloqueados antes do cálculo: serializa com o cancelamento de cada título
        List<ContaReceber> ativos = d.consignacao() == null ? ativosDe(d)
                : contaReceberRepository.findAtivosDaConsignacaoForUpdate(d.consignacao().getId());
        DocumentoFinanceiroDTOs.Resumo antes = resumo(d, ativos);
        if (!antes.podeGerar()) throw new ItemInvalidoException(antes.motivoBloqueio());

        CategoriaReceita categoria = categoriaRepository.findFirstByNomeIgnoreCaseAndPaiNomeIgnoreCase(CATEGORIA_SUBGRUPO, CATEGORIA_GRUPO)
                .orElseThrow(() -> new ItemInvalidoException("A categoria de receita \"" + CATEGORIA_GRUPO + " > " + CATEGORIA_SUBGRUPO + "\" não foi encontrada."));
        LocalDate hoje = LocalDate.now();
        // dataEmissao (opcional, aditivo): permite lançar o título com a data real do documento (vencimento não pode ser anterior à emissão)
        if (r.dataEmissao() != null && r.dataEmissao().isAfter(hoje)) throw new ItemInvalidoException("A data de emissão não pode ser futura.");
        LocalDate emissao = r.dataEmissao() == null ? hoje : r.dataEmissao();
        LocalDate vencimento = r.dataVencimento() == null ? emissao : r.dataVencimento();
        String descricao = r.descricao() == null || r.descricao().isBlank() ? DocumentoFinanceiroCalculo.descricaoAutomatica(d.tipo(), d.consignacao() == null ? null : d.consignacao().getId(), d.id())
                : r.descricao().trim();
        ContaReceberRequestDTO.Parcelamento parcelamento = parcelas == 1 ? null : new ContaReceberRequestDTO.Parcelamento(parcelas, vencimento,
                r.intervalo() == null ? IntervaloParcelamento.MENSAL : r.intervalo(), r.datas(), null);
        ContaReceberRequestDTO pedidoTitulo = new ContaReceberRequestDTO(descricao, d.cliente().getId(), null, null, categoria.getId(), r.centroCustoId(),
                antes.saldoATitular(), emissao, null, vencimento, null, r.formaPagamentoId(), r.observacao(), parcelamento);

        ContaReceberService.Criados criados = contaReceberService.criarTitulos(pedidoTitulo,
                new ContaReceberService.Origem(d.consignacao(), d.preAcerto(), d.acerto()));

        ContaReceberDetalheDTO.Recebimento recebimento = null;
        if (r.recebimento() != null) {
            recebimento = recebimentoService.receberNoAto(criados.titulos().get(0), r.recebimento());
        }

        List<ContaReceberResumoDTO> resumos = new ArrayList<>();
        for (ContaReceber t : criados.titulos()) resumos.add(mapper.resumo(t, hoje));
        List<ContaReceber> ativosDepois = ativosDe(d);
        return new DocumentoFinanceiroDTOs.GerarResposta(criados.grupo(), resumos, recebimento, resumo(d, ativosDepois));
    }

}
