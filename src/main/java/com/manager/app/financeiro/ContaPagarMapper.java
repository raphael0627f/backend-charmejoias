package com.manager.app.financeiro;

import com.manager.app.financeiro.dto.AnexoDTO;
import com.manager.app.financeiro.dto.ContaPagarDetalheDTO;
import com.manager.app.financeiro.dto.ContaPagarResumoDTO;
import com.manager.app.financeiro.dto.ContaReceberResumoDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
@RequiredArgsConstructor
public class ContaPagarMapper {

    private final FinanceiroMapper mapper;
    private final ExcedenteAcertoRepository excedenteRepository;

    // origem do excedente da devolução: tipo (ACERTO | PRE_ACERTO), número do documento (o que o usuário enxerga) e consignação; tudo nulo nos demais títulos
    private record OrigemExcedente(String tipo, Long documentoId, Long consignacaoId) {
    }

    private OrigemExcedente origemExcedente(ContaPagar c) {
        if (c.getExcedenteId() == null) return new OrigemExcedente(null, null, null);
        return excedenteRepository.findById(c.getExcedenteId()).map(e -> new OrigemExcedente(e.getOrigem().name(),
                e.getOrigem() == ExcedenteAcerto.Origem.PRE_ACERTO ? e.getPreAcertoId() : (e.getAcerto() == null ? null : e.getAcerto().getId()),
                e.getConsignacao() == null ? null : e.getConsignacao().getId())).orElse(new OrigemExcedente(null, null, null));
    }

    public ContaPagarResumoDTO resumo(ContaPagar c, LocalDate hoje) {
        return resumo(c, hoje, 0);
    }

    public ContaPagarResumoDTO resumo(ContaPagar c, LocalDate hoje, int quantidadeAnexos) {
        return resumo(c, hoje, quantidadeAnexos, TotaisPagamento.ZERO);
    }

    public ContaPagarResumoDTO resumo(ContaPagar c, LocalDate hoje, int quantidadeAnexos, TotaisPagamento aplicado) {
        java.math.BigDecimal aberto = ContaPagarCalculo.valorAberto(c.getSituacao(), c.getValor(), c.getValorPago());
        EncargosPrevistos previstos = c.encargosPrevistos();
        EncargosPrevistos.Restante restante = previstos.restante(aplicado.juros(), aplicado.multa(), aplicado.desconto(), aberto);
        OrigemExcedente origem = origemExcedente(c);
        return new ContaPagarResumoDTO(c.getId(), c.getNumero(), c.getDescricao(), c.getFavorecido(), categoria(c.getCategoria()),
                c.getCentroCusto() == null ? null : new ContaPagarResumoDTO.Ref(c.getCentroCusto().getId(), c.getCentroCusto().getNome()),
                c.getFormaPrevista() == null ? null : new ContaPagarResumoDTO.Ref(c.getFormaPrevista().getId(), c.getFormaPrevista().getNome()),
                CalculoFinanceiro.arredondar(c.getValor()), CalculoFinanceiro.arredondar(c.getValorPago()),
                aberto, c.getEmissao(), c.getCompetencia(),
                c.getVencimento(), c.getDocumento(), c.getSituacao(),
                ContaPagarCalculo.situacaoExibicao(c.getSituacao(), c.getVencimento(), hoje), c.getGrupoParcelamentoId(),
                c.getParcelaNumero(), c.getParcelaTotal(), c.getCancelamentoMotivo(), c.getCancelamentoEm(), quantidadeAnexos, c.getRecorrenciaId(), c.isEstimado(),
                c.getCliente() == null ? null : new ContaReceberResumoDTO.ClienteRef(c.getCliente().getId(), c.getCliente().getCodigo(), c.getCliente().getNome(), ContaReceberMapper.documentoDe(c.getCliente())),
                c.getExcedenteId(), c.getExcedenteId() == null ? "MANUAL" : "DEVOLUCAO_CLIENTE", origem.tipo(), origem.tipo(), origem.documentoId(), origem.consignacaoId(),
                previstos.juros(), previstos.multa(), previstos.desconto(), restante.juros(), restante.multa(), restante.desconto(), restante.total());
    }

    public ContaPagarDetalheDTO detalhe(ContaPagar c, LocalDate hoje, List<ContaPagarPagamento> pagamentos, List<ContaPagar> parcelas,
                                        List<ContaPagarEvento> eventos, java.util.Map<Long, Long> movimentacoes, java.util.Map<Long, Integer> anexosPorTitulo,
                                        List<ContaPagarAnexo> anexos, ContaPagarDetalheDTO.RecorrenciaResumo recorrencia,
                                        java.util.Map<Long, TotaisPagamento> aplicadosDasParcelas) {
        ContaPagarResumoDTO r = resumo(c, hoje, anexosPorTitulo.getOrDefault(c.getId(), 0), TotaisPagamento.de(c.getId(), pagamentos));
        ContaPagarDetalheDTO.Cancelamento cancelamento = c.getCancelamentoEm() == null ? null
                : new ContaPagarDetalheDTO.Cancelamento(c.getCancelamentoMotivo(), c.getCancelamentoEm(), mapper.usuario(c.getCanceladoPor()));
        List<ContaPagarPagamento> ativos = pagamentos.stream().filter(p -> !p.isEstornada()).toList();
        return new ContaPagarDetalheDTO(r.id(), r.numero(), r.descricao(), r.favorecido(), r.categoria(), r.centroCusto(), r.formaPrevista(),
                r.valor(), r.valorPago(), r.valorAberto(), r.emissao(), r.competencia(), r.vencimento(), r.documento(), c.getLinhaDigitavel(),
                c.getObservacao(), r.situacao(), r.situacaoExibicao(), r.grupoParcelamentoId(), r.parcelaNumero(), r.parcelaTotal(),
                c.getRecorrenciaId(), cancelamento, pagamentos.stream().map(b -> pagamento(b, movimentacoes.get(b.getId()))).toList(),
                parcelas.stream().map(p -> resumo(p, hoje, anexosPorTitulo.getOrDefault(p.getId(), 0), TotaisPagamento.de(aplicadosDasParcelas, p.getId()))).toList(),
                eventos.stream().map(e -> new ContaPagarDetalheDTO.Evento(e.getId(), e.getEvento(), e.getDetalhe(),
                        mapper.usuario(e.getUsuario()), e.getDataHora())).toList(),
                c.getCreatedAt(), c.getUpdatedAt(), mapper.usuario(c.getCreatedBy()), mapper.usuario(c.getUpdatedBy()), recorrencia, anexos.stream().map(this::anexo).toList(), c.isEstimado(), r.cliente(), r.excedenteId(), r.origem(), r.excedenteOrigem(), r.documentoOrigemTipo(), r.documentoOrigemId(), r.consignacaoId(),
                r.jurosPrevisto(), r.multaPrevista(), r.descontoPrevisto(), r.jurosPrevistoRestante(), r.multaPrevistaRestante(), r.descontoPrevistoRestante(),
                r.totalPrevisto(), soma(ativos, ContaPagarPagamento::getValorTotal), soma(ativos, ContaPagarPagamento::getValorPrincipal),
                soma(ativos, ContaPagarPagamento::getJuros), soma(ativos, ContaPagarPagamento::getMulta), soma(ativos, ContaPagarPagamento::getDesconto));
    }

    private static java.math.BigDecimal soma(List<ContaPagarPagamento> pagamentos,
                                             java.util.function.Function<ContaPagarPagamento, java.math.BigDecimal> campo) {
        return CalculoFinanceiro.arredondar(pagamentos.stream().map(campo).filter(java.util.Objects::nonNull)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
    }

    public AnexoDTO anexo(ContaPagarAnexo a) {
        return new AnexoDTO(a.getId(), a.getTipo(), a.getNomeOriginal(), a.getTipoConteudo(), a.getTamanho(), a.getPagamento() == null ? null : a.getPagamento().getId(),
                a.getCreatedAt(), mapper.usuario(a.getCreatedBy()));
    }

    public ContaPagarDetalheDTO.Pagamento pagamento(ContaPagarPagamento b, Long movimentacaoId) {
        return new ContaPagarDetalheDTO.Pagamento(b.getId(), b.getDataPagamento(), b.getValorPrincipal(), b.getJuros(), b.getMulta(), b.getDesconto(),
                b.getValorTotal(), b.isDesconto() ? null : new ContaPagarResumoDTO.Ref(b.getBanco().getId(), b.getBanco().getNome()),
                b.isDesconto() ? new ContaPagarResumoDTO.Ref(null, "Quitado com desconto") : new ContaPagarResumoDTO.Ref(b.getFormaPagamento().getId(), b.getFormaPagamento().getNome()), b.getObservacao(),
                b.isEstornada(), b.getEstornoMotivo(), b.getEstornadaEm(), mapper.usuario(b.getEstornadaPor()), b.getCreatedAt(),
                mapper.usuario(b.getCreatedBy()), movimentacaoId, b.getOrigem().name());
    }

    private ContaPagarResumoDTO.CategoriaRef categoria(CategoriaDespesa c) {
        CategoriaDespesa pai = c.getPai();
        return new ContaPagarResumoDTO.CategoriaRef(c.getId(), c.getNome(), pai == null ? null : pai.getId(), pai == null ? null : pai.getNome());
    }
}
