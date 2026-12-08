package com.manager.app.financeiro;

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

// somente leitura, em lote e com três consultas fixas: pré-acertos das consignações, totais dos produtos e títulos ativos
@Service
@RequiredArgsConstructor
public class SituacaoFinanceiraConsignacaoService {

    static final int LIMITE = 500;

    private final PreAcertoConsignacaoRepository preAcertoRepository;
    private final PreAcertoConsignacaoProdutoRepository produtoRepository;
    private final ContaReceberRepository contaReceberRepository;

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

        BigDecimal zero = CalculoFinanceiro.arredondar(BigDecimal.ZERO);
        return ids.stream().map(id -> {
            PreAcertoConsignacao p = porConsignacao.get(id);
            if (p == null) return new SituacaoFinanceiraConsignacaoDTOs.Item(id, null, zero, false, zero, zero);
            List<ContaReceber> proprios = titulos.getOrDefault(p.getId(), List.of());
            BigDecimal abatido = zero;
            BigDecimal saldo = zero;
            for (ContaReceber t : proprios) {
                abatido = abatido.add(CalculoFinanceiro.arredondar(t.getValorRecebido()));
                saldo = saldo.add(ContaReceberCalculo.valorAberto(t.getSituacao(), t.getValor(), t.getValorRecebido()));
            }
            return new SituacaoFinanceiraConsignacaoDTOs.Item(id, p.getId(),
                    DocumentoFinanceiroCalculo.valorPreAcerto(somas.getOrDefault(p.getId(), BigDecimal.ZERO), p.getDesconto()),
                    !proprios.isEmpty(), abatido, saldo);
        }).toList();
    }
}
