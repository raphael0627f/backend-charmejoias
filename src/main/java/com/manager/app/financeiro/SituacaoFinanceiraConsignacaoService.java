package com.manager.app.financeiro;

import com.manager.app.acertoconsignacao.AcertoConsignacao;
import com.manager.app.acertoconsignacao.AcertoConsignacaoRepository;
import com.manager.app.financeiro.dto.SituacaoFinanceiraConsignacaoDTOs;
import com.manager.app.preacerto.PreAcertoConsignacao;
import com.manager.app.preacerto.PreAcertoConsignacaoProdutoRepository;
import com.manager.app.preacerto.PreAcertoConsignacaoRepository;
import com.manager.app.preacerto.PreAcertoConsignacaoTotaisProjecao;
import com.manager.app.shared.exception.ItemInvalidoException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

// somente leitura, em lote e com quantidade fixa de consultas (pré-acertos, totais, acertos confirmados, produtos e títulos ativos).
// Há no máximo um pré-acerto e um acerto por consignação e cada título pertence a um só documento: nada é contado duas vezes.
@Service
@RequiredArgsConstructor
public class SituacaoFinanceiraConsignacaoService {

    static final int LIMITE = 500;

    private final PreAcertoConsignacaoRepository preAcertoRepository;
    private final PreAcertoConsignacaoProdutoRepository produtoRepository;
    private final ContaReceberRepository contaReceberRepository;
    private final AcertoConsignacaoRepository acertoRepository;
    private final ExcedenteAcertoRepository excedenteRepository;

    @Transactional(readOnly = true)
    public List<SituacaoFinanceiraConsignacaoDTOs.Item> consultar(SituacaoFinanceiraConsignacaoDTOs.Request r) {
        if (r == null || r.consignacaoIds() == null) throw new ItemInvalidoException("Informe as consignações.");
        if (r.consignacaoIds().stream().anyMatch(Objects::isNull)) throw new ItemInvalidoException("A lista de consignações contém um identificador inválido.");
        Set<Long> ids = new LinkedHashSet<>(r.consignacaoIds());
        if (ids.size() > LIMITE) throw new ItemInvalidoException("Informe no máximo " + LIMITE + " consignações por vez.");
        if (ids.isEmpty()) return List.of();

        // consignação cancelada é tratada como sem pré-acerto
        Map<Long, PreAcertoConsignacao> porConsignacao = new HashMap<>();
        for (PreAcertoConsignacao p : preAcertoRepository.findNaoCanceladosDasConsignacoes(ids)) {
            porConsignacao.merge(p.getConsignacao().getId(), p, (a, b) -> a.getId() > b.getId() ? a : b);
        }
        List<Long> preAcertos = porConsignacao.values().stream().map(PreAcertoConsignacao::getId).toList();
        Map<Long, BigDecimal> somas = new HashMap<>();
        Map<Long, List<ContaReceber>> titulos = new HashMap<>();
        if (!preAcertos.isEmpty()) {
            for (PreAcertoConsignacaoTotaisProjecao t : produtoRepository.buscarTotais(preAcertos)) somas.put(t.getPreAcertoId(), t.getValorTotal());
            for (ContaReceber t : contaReceberRepository.findAtivosDosPreAcertos(preAcertos)) {
                titulos.computeIfAbsent(t.getPreAcerto().getId(), k -> new ArrayList<>()).add(t);
            }
        }

        Map<Long, AcertoConsignacao> acertos = new HashMap<>();
        for (AcertoConsignacao x : acertoRepository.findConfirmadosDasConsignacoes(ids)) acertos.put(x.getConsignacao().getId(), x);
        Map<Long, List<ContaReceber>> titulosDoAcerto = new HashMap<>();
        if (!acertos.isEmpty()) {
            // carrega de uma vez os itens usados no valor do acerto
            acertoRepository.carregarProdutosDasConsignacoes(acertos.keySet());
            for (ContaReceber t : contaReceberRepository.findAtivosDosAcertos(acertos.values().stream().map(AcertoConsignacao::getId).toList())) {
                titulosDoAcerto.computeIfAbsent(t.getAcerto().getId(), k -> new ArrayList<>()).add(t);
            }
        }

        Map<Long, BigDecimal> excedentes = new HashMap<>();
        if (!porConsignacao.isEmpty() || !acertos.isEmpty()) {
            for (Object[] linha : excedenteRepository.somaADestinarPorConsignacao(ids)) excedentes.put((Long) linha[0], (BigDecimal) linha[1]);
        }

        BigDecimal zero = CalculoFinanceiro.arredondar(BigDecimal.ZERO);
        return ids.stream().map(id -> {
            PreAcertoConsignacao p = porConsignacao.get(id);
            AcertoConsignacao acerto = acertos.get(id);
            List<ContaReceber> considerados = new ArrayList<>(p == null ? List.of() : titulos.getOrDefault(p.getId(), List.of()));
            if (acerto != null) {
                for (ContaReceber t : titulosDoAcerto.getOrDefault(acerto.getId(), List.of())) {
                    if (!considerados.contains(t)) considerados.add(t);
                }
            }
            BigDecimal titulado = zero;
            BigDecimal abatido = zero;
            BigDecimal saldo = zero;
            for (ContaReceber t : considerados) {
                titulado = titulado.add(CalculoFinanceiro.arredondar(t.getValor()));
                abatido = abatido.add(CalculoFinanceiro.arredondar(t.getValorRecebido()));
                saldo = saldo.add(ContaReceberCalculo.valorAberto(t.getSituacao(), t.getValor(), t.getValorRecebido()));
            }
            BigDecimal valorPreAcerto = p == null ? zero
                    : DocumentoFinanceiroCalculo.valorPreAcerto(somas.getOrDefault(p.getId(), BigDecimal.ZERO), p.getDesconto()).max(zero);
            BigDecimal valorAcerto = acerto == null ? zero : CalculoFinanceiro.arredondar(acerto.getValorTotalComDesconto()).max(zero);
            // com acerto: saldo dos títulos + parte do acerto ainda sem título; sem acerto: saldo dos títulos ou, sem título, o pré-acerto
            BigDecimal emAberto = acerto != null ? saldo.add(DocumentoFinanceiroCalculo.saldo(valorAcerto, titulado).saldoATitular())
                    : considerados.isEmpty() ? valorPreAcerto : saldo;
            return new SituacaoFinanceiraConsignacaoDTOs.Item(id, p == null ? null : p.getId(), valorPreAcerto, !considerados.isEmpty(), abatido, saldo,
                    acerto != null, acerto == null ? null : acerto.getId(), valorAcerto, emAberto,
                    p == null && acerto == null ? zero : CalculoFinanceiro.arredondar(excedentes.getOrDefault(id, BigDecimal.ZERO)));
        }).toList();
    }
}
