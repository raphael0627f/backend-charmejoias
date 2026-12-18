package com.manager.app.produto;

import com.manager.app.shared.exception.ItemInvalidoException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// resolve uma lista de códigos (colada no pedido) em lote: mesma regra da busca exata (SKU/código de barras do produto ou de variação ativa; se nada bater,
// referência), só produtos ativos, código exato sem diferenciar maiúsculas/minúsculas. Duas consultas no total, independentemente do tamanho da lista.
@Component
@RequiredArgsConstructor
public class ProdutoResolucaoCodigos {

    public static final int LIMITE = 500;

    private final ProdutoRepository repository;

    public record Resolucao(String codigo, List<Produto> produtos, Long variacaoId, Produto inativo) {
        public Resolucao(String codigo, List<Produto> produtos, Long variacaoId) {
            this(codigo, produtos, variacaoId, null);
        }
    }

    // normaliza: remove espaços e linhas vazias, ignora caixa e colapsa duplicados (a primeira ocorrência define a posição). Chave = código em maiúsculas, valor = como foi digitado
    static Map<String, String> normalizar(List<String> codigos) {
        if (codigos == null || codigos.isEmpty()) throw new ItemInvalidoException("Informe ao menos um código.");
        Map<String, String> distintos = new LinkedHashMap<>();
        for (String c : codigos) {
            if (c == null) continue;
            String t = c.trim();
            if (t.isEmpty()) continue;
            distintos.putIfAbsent(t.toUpperCase(Locale.ROOT), t);
        }
        if (distintos.isEmpty()) throw new ItemInvalidoException("Informe ao menos um código.");
        if (distintos.size() > LIMITE) throw new ItemInvalidoException("Informe no máximo " + LIMITE + " códigos por vez.");
        return distintos;
    }

    public List<Resolucao> resolver(List<String> codigos, ClasseProduto classe) {
        Map<String, String> distintos = normalizar(codigos);
        Map<String, List<Produto>> porCodigo = new LinkedHashMap<>();
        Map<String, Long> variacaoPorCodigo = new LinkedHashMap<>();

        for (Produto p : repository.buscarExataPorSkuOuCodigoBarrasEmLote(distintos.keySet(), classe)) {
            for (String chave : chavesDoProduto(p, distintos.keySet(), variacaoPorCodigo)) {
                porCodigo.computeIfAbsent(chave, k -> new ArrayList<>()).add(p);
            }
        }
        Set<String> semResultado = new LinkedHashSet<>(distintos.keySet());
        semResultado.removeAll(porCodigo.keySet());
        if (!semResultado.isEmpty()) {
            for (Produto p : repository.buscarExataPorReferenciaEmLote(semResultado, classe)) {
                String ref = p.getReferencia() == null ? null : p.getReferencia().trim().toUpperCase(Locale.ROOT);
                if (ref != null && semResultado.contains(ref)) porCodigo.computeIfAbsent(ref, k -> new ArrayList<>()).add(p);
            }
        }

        // o que sobrou: pode existir só como produto inativo (ou variação inativa); uma consulta para todos os restantes
        Set<String> restantes = new LinkedHashSet<>(distintos.keySet());
        restantes.removeAll(porCodigo.keySet());
        Map<String, Produto> inativos = new LinkedHashMap<>();
        if (!restantes.isEmpty()) {
            for (Produto p : repository.buscarInativosEmLote(restantes, classe)) {
                for (String chave : codigosDoProduto(p)) {
                    if (restantes.contains(chave)) inativos.putIfAbsent(chave, p);
                }
            }
        }

        List<Resolucao> resultado = new ArrayList<>();
        for (Map.Entry<String, String> e : distintos.entrySet()) {
            List<Produto> produtos = porCodigo.getOrDefault(e.getKey(), List.of());
            resultado.add(new Resolucao(e.getValue(), produtos, produtos.isEmpty() ? null : variacaoPorCodigo.get(e.getKey() + "|" + produtos.get(0).getId()),
                    produtos.isEmpty() ? inativos.get(e.getKey()) : null));
        }
        return resultado;
    }

    // códigos (em maiúsculas) do conjunto pedido que este produto atende pelo próprio SKU/código de barras ou pelos de variação ATIVA; registra a variação que bateu
    private static Set<String> chavesDoProduto(Produto p, Set<String> pedidos, Map<String, Long> variacaoPorCodigo) {
        Set<String> achados = new LinkedHashSet<>();
        adicionar(achados, pedidos, p.getSku());
        adicionar(achados, pedidos, p.getCodigoBarras());
        if (p.getVariacoes() != null) {
            for (ProdutoVariacao v : p.getVariacoes()) {
                if (!v.isAtivo()) continue;
                for (String codigo : new String[]{v.getSku(), v.getCodigoBarras()}) {
                    String chave = codigo == null ? null : codigo.trim().toUpperCase(Locale.ROOT);
                    if (chave != null && pedidos.contains(chave)) {
                        achados.add(chave);
                        variacaoPorCodigo.putIfAbsent(chave + "|" + p.getId(), v.getId());
                    }
                }
            }
        }
        return achados;
    }

    // todos os códigos (maiúsculos) pelos quais o produto pode ser achado: próprio e de qualquer variação
    private static Set<String> codigosDoProduto(Produto p) {
        Set<String> todos = new LinkedHashSet<>();
        for (String c : new String[]{p.getSku(), p.getCodigoBarras(), p.getReferencia()}) {
            if (c != null && !c.isBlank()) todos.add(c.trim().toUpperCase(Locale.ROOT));
        }
        if (p.getVariacoes() != null) {
            for (ProdutoVariacao v : p.getVariacoes()) {
                for (String c : new String[]{v.getSku(), v.getCodigoBarras()}) {
                    if (c != null && !c.isBlank()) todos.add(c.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        return todos;
    }

    private static void adicionar(Set<String> achados, Set<String> pedidos, String codigo) {
        String chave = codigo == null ? null : codigo.trim().toUpperCase(Locale.ROOT);
        if (chave != null && pedidos.contains(chave)) achados.add(chave);
    }
}
