package com.manager.app.montagem;

import com.manager.app.montagem.dto.MontagemConferenciaDTO;
import com.manager.app.montagem.dto.MontagemConferenciaDTO.AvulsoSemVinculo;
import com.manager.app.montagem.dto.MontagemConferenciaDTO.PedidoNaoSeparado;
import com.manager.app.montagem.dto.MontagemConferenciaDTO.ProdutoLinha;
import com.manager.app.pedido.CategoriaPedido;
import com.manager.app.pedido.Pedido;
import com.manager.app.pedido.PedidoProduto;
import com.manager.app.pedido.StatusPedido;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoVariacao;
import com.manager.app.shared.TipoItem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// confere os produtos dos pedidos da montagem: eles precisam ser INCLUÍDOS (somados) numa consignação da montagem.
// Os produtos do pedido não são "cobertos" pelo que a consignação já tem: consignação com 3 do produto e pedido
// com 4 -> inclui os 4, totalizando 7. O que já foi incluído fica registrado por item de pedido
// (MontagemItemIncluido), por isso a conferência parte do pendente de cada item.
// Registros novos guardam o produto/variação do item no momento da inclusão e só valem enquanto: (a) o item do
// pedido ainda aponta para esse produto/variação (troca de vínculo na separação devolve o item a pendente) e (b) o
// total incluído por (consignação, produto, variação) não excede o que a consignação tem hoje desse produto/variação
// (o excedente é descontado dos registros mais recentes primeiro). Consignação que não está mais na montagem não
// conta. Limite: não distingue unidade pré-existente na consignação de unidade do pedido (resultado conservador).
// Registros legados (sem produto gravado) seguem o comportamento antigo.
// Só olha pedidos do tipo PRODUTO e não cancelados; itens totalmente cancelados não contam.
// Pedidos de O.S. não têm os produtos conferidos (só precisam estar separados).
@Component
@RequiredArgsConstructor
public class MontagemConferencia {

    private final MontagemItemIncluidoRepository itemIncluidoRepository;

    // um item de pedido (com produto cadastrado) e quanto dele ainda precisa ser incluído numa consignação
    public record ItemPendente(PedidoProduto item, Pedido pedido, int disponivel, int incluido, int pendente, boolean separado) {
    }

    private static class Acumulado {
        Produto produto;
        ProdutoVariacao variacao;
        int necessario;
        int incluido;
        int faltando;
        int faltandoSeparados;
        final Set<Long> pedidosIds = new LinkedHashSet<>();
    }

    private static String chave(UUID produtoId, Long variacaoId){
        return produtoId + ":" + (variacaoId != null ? variacaoId : "");
    }

    private static int disponivel(PedidoProduto item){
        int cancelada = item.getQuantidadeCancelada() != null ? item.getQuantidadeCancelada() : 0;
        return item.getQuantidade() - cancelada;
    }

    private static boolean contaProdutos(Pedido pedido){
        return pedido.getStatus() != StatusPedido.CANCELADO
                && pedido.getTipo() == TipoItem.PRODUTO
                && pedido.getCategoria() != CategoriaPedido.ORDEM_SERVICO;
    }

    private static boolean separado(Pedido pedido){
        return pedido.getStatus() == StatusPedido.SEPARADO || pedido.getStatus() == StatusPedido.ENVIADO;
    }

    // um registro de inclusão e quanto dele ainda vale (valido); legado = registro antigo, sem produto gravado
    public record RegistroValido(MontagemItemIncluido registro, int valido, boolean legado) {
    }

    // quanto já foi incluído, por item de pedido, nas consignações desta montagem
    private Map<Long, Integer> incluidoPorItem(MontagemMostruario montagem){
        Map<Long, Integer> mapa = new HashMap<>();
        for (RegistroValido r : registrosValidos(montagem, true)) {
            if (r.legado() || r.valido() > 0) mapa.merge(r.registro().getPedidoProdutoId(), r.valido(), Integer::sum);
        }
        return mapa;
    }

    // sobra de um registro de inclusão: quanto do que foi incluído a consignação ainda tem e o pedido já não pede (nova quantidade do registro = fica)
    public record SobraRegistro(MontagemItemIncluido registro, Pedido pedido, int quantidade, int fica) {
    }

    // derivada (sem coluna): registrado - o que o item do pedido ainda justifica, limitada ao que a consignação realmente tem. Não considera
    // registro legado (sem produto) nem montagem concluída/cancelada
    public List<SobraRegistro> sobrasRegistros(MontagemMostruario montagem){
        List<SobraRegistro> sobras = new ArrayList<>();
        if (montagem.getStatus() == StatusMontagem.CONCLUIDA || montagem.getStatus() == StatusMontagem.CANCELADA) return sobras;
        Map<Long, PedidoProduto> itens = new HashMap<>();
        Map<Long, Pedido> pedidoDoItem = new HashMap<>();
        for (Pedido pedido : montagem.getPedidos()) {
            for (PedidoProduto item : pedido.getProdutos()) {
                itens.put(item.getId(), item);
                pedidoDoItem.put(item.getId(), pedido);
            }
        }
        for (RegistroValido r : registrosValidos(montagem, false)) {
            if (r.legado() || r.valido() <= 0) continue;
            MontagemItemIncluido registro = r.registro();
            PedidoProduto item = itens.get(registro.getPedidoProdutoId());
            if (item == null) continue;
            Pedido pedido = pedidoDoItem.get(registro.getPedidoProdutoId());
            boolean mesmo = item.getProduto() != null && registro.getProdutoId().equals(item.getProduto().getId())
                    && java.util.Objects.equals(registro.getProdutoVariacaoId(), item.getProdutoVariacao() != null ? item.getProdutoVariacao().getId() : null);
            int quantidade = registro.getQuantidade() != null ? registro.getQuantidade() : 0;
            int justificado = (pedido.getStatus() == StatusPedido.CANCELADO || !mesmo) ? 0 : Math.min(quantidade, disponivel(item));
            int sobra = Math.max(0, r.valido() - justificado); // só o que a consignação tem acima do que o pedido ainda justifica
            if (sobra > 0) sobras.add(new SobraRegistro(registro, pedido, sobra, justificado));
        }
        return sobras;
    }

    // quanto de cada registro de inclusão ainda existe de fato nas consignações da montagem (mais antigo primeiro: o limite pelo
    // conteúdo real reduz os mais recentes). exigirItemIgual = true: o item do pedido precisa ainda apontar para o produto/variação gravado
    // (regra da conferência); false: só interessa o que foi gravado na inclusão (usado para retirar da consignação o que o pedido incluiu)
    public List<RegistroValido> registrosValidos(MontagemMostruario montagem, boolean exigirItemIgual){
        Map<Long, PedidoProduto> itens = new HashMap<>();
        for (Pedido pedido : montagem.getPedidos()) {
            for (PedidoProduto item : pedido.getProdutos()) {
                itens.put(item.getId(), item);
            }
        }
        Map<String, Integer> existente = new HashMap<>();
        for (var consignacao : montagem.getConsignacoes()) {
            if (Boolean.TRUE.equals(consignacao.getCancelada())) continue;
            for (var cp : consignacao.getProdutos()) {
                if (cp.isExtra() || cp.getProduto() == null) continue; // extras não entram na conferência

                existente.merge(hash(consignacao.getId(), cp.getProduto().getId(),
                        cp.getProdutoVariacao() != null ? cp.getProdutoVariacao().getId() : null),
                        cp.getQuantidade() != null ? cp.getQuantidade() : 0, Integer::sum);
            }
        }
        Set<Long> consignacoesDaMontagem = new HashSet<>();
        montagem.getConsignacoes().forEach(c -> consignacoesDaMontagem.add(c.getId()));

        List<MontagemItemIncluido> registros = new ArrayList<>(itemIncluidoRepository.findByMontagemId(montagem.getId()));
        registros.sort(java.util.Comparator
                .comparing(MontagemItemIncluido::getCreatedAt, java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()))
                .thenComparing(MontagemItemIncluido::getId, java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())));

        boolean congelada = montagem.getStatus() == StatusMontagem.CONCLUIDA || montagem.getStatus() == StatusMontagem.CANCELADA;
        List<RegistroValido> resultado = new ArrayList<>();
        Map<String, Integer> restante = new HashMap<>(existente);
        for (MontagemItemIncluido registro : registros) {
            int quantidade = registro.getQuantidade() != null ? registro.getQuantidade() : 0;
            if (registro.getProdutoId() == null || congelada) { // legado, ou montagem concluída/cancelada (não muda)
                resultado.add(new RegistroValido(registro, quantidade, registro.getProdutoId() == null));
                continue;
            }
            if (exigirItemIgual) {
                PedidoProduto item = itens.get(registro.getPedidoProdutoId());
                if (item == null || item.getProduto() == null
                        || !registro.getProdutoId().equals(item.getProduto().getId())
                        || !java.util.Objects.equals(registro.getProdutoVariacaoId(),
                                item.getProdutoVariacao() != null ? item.getProdutoVariacao().getId() : null)) {
                    resultado.add(new RegistroValido(registro, 0, false)); // troca de vínculo: o registro não vale mais para o item
                    continue;
                }
            }
            if (!consignacoesDaMontagem.contains(registro.getConsignacaoId())) {
                resultado.add(new RegistroValido(registro, 0, false));
                continue;
            }
            String h = hash(registro.getConsignacaoId(), registro.getProdutoId(), registro.getProdutoVariacaoId());
            int valido = Math.min(quantidade, restante.getOrDefault(h, 0));
            restante.merge(h, -valido, Integer::sum);
            resultado.add(new RegistroValido(registro, valido, false));
        }
        return resultado;
    }

    private static String nomeNaConsignacao(MontagemMostruario montagem, Long consignacaoId, UUID produtoId){
        return montagem.getConsignacoes().stream().filter(c -> c.getId().equals(consignacaoId))
                .flatMap(c -> c.getProdutos().stream())
                .filter(cp -> !cp.isExtra())
                .filter(cp -> cp.getProduto() != null && cp.getProduto().getId().equals(produtoId))
                .map(cp -> java.util.Optional.ofNullable(cp.getProduto().getNome())).findFirst().flatMap(x -> x).orElse(null);
    }

    private static String hash(Long consignacaoId, UUID produtoId, Long variacaoId){
        return consignacaoId + "|" + chave(produtoId, variacaoId);
    }

    // itens de pedido com produto cadastrado e a quantidade que ainda falta incluir (disponível - já incluído)
    public List<ItemPendente> itensPendentes(MontagemMostruario montagem){
        Map<Long, Integer> incluidos = incluidoPorItem(montagem);
        List<ItemPendente> itens = new ArrayList<>();
        for (Pedido pedido : montagem.getPedidos()) {
            if (!contaProdutos(pedido)) continue;
            for (PedidoProduto item : pedido.getProdutos()) {
                int disponivel = disponivel(item);
                if (disponivel <= 0 || item.getProduto() == null) continue;
                int incluido = Math.min(incluidos.getOrDefault(item.getId(), 0), disponivel);
                itens.add(new ItemPendente(item, pedido, disponivel, incluido, disponivel - incluido, separado(pedido)));
            }
        }
        return itens;
    }

    // grupo(s) do produto (só os de tipo PRODUTO), juntos por " / "
    private static String nomesDosGrupos(com.manager.app.produto.Produto produto){
        if (produto.getGrupos() == null) return null;
        String nomes = produto.getGrupos().stream()
                .filter(g -> g.getTipo() == com.manager.app.grupo.TipoGrupo.PRODUTO)
                .map(com.manager.app.grupo.Grupo::getNome)
                .collect(java.util.stream.Collectors.joining(" / "));
        return nomes.isEmpty() ? null : nomes;
    }

    public MontagemConferenciaDTO calcular(MontagemMostruario montagem){
        Map<String, Acumulado> acumulados = new LinkedHashMap<>();
        List<AvulsoSemVinculo> avulsos = new ArrayList<>();
        List<PedidoNaoSeparado> naoSeparados = new ArrayList<>();

        for (Pedido pedido : montagem.getPedidos()) {
            if (pedido.getStatus() == StatusPedido.CANCELADO || pedido.getTipo() != TipoItem.PRODUTO) continue;
            if (!separado(pedido)) {
                naoSeparados.add(new PedidoNaoSeparado(pedido.getId(), pedido.getStatus()));
            }
            if (pedido.getCategoria() == CategoriaPedido.ORDEM_SERVICO) continue;

            for (PedidoProduto item : pedido.getProdutos()) {
                int disponivel = disponivel(item);
                if (disponivel > 0 && item.getProduto() == null) {
                    avulsos.add(new AvulsoSemVinculo(pedido.getId(), item.getId(), item.getDescricao(), disponivel));
                }
            }
        }

        for (ItemPendente p : itensPendentes(montagem)) {
            PedidoProduto item = p.item();
            Long variacaoId = item.getProdutoVariacao() != null ? item.getProdutoVariacao().getId() : null;
            Acumulado acumulado = acumulados.computeIfAbsent(chave(item.getProduto().getId(), variacaoId), k -> {
                Acumulado novo = new Acumulado();
                novo.produto = item.getProduto();
                novo.variacao = item.getProdutoVariacao();
                return novo;
            });
            acumulado.necessario += p.disponivel();
            acumulado.incluido += p.incluido();
            acumulado.faltando += p.pendente();
            if (p.separado()) {
                acumulado.faltandoSeparados += p.pendente();
            }
            acumulado.pedidosIds.add(p.pedido().getId());
        }

        List<ProdutoLinha> linhas = acumulados.values().stream()
                .map(a -> new ProdutoLinha(
                        a.produto.getId(),
                        a.variacao != null ? a.variacao.getId() : null,
                        a.variacao != null && a.variacao.getSku() != null ? a.variacao.getSku() : a.produto.getSku(),
                        a.produto.getNome(),
                        a.produto.getCategoria() != null ? a.produto.getCategoria().getNome() : null,
                        nomesDosGrupos(a.produto),
                        a.variacao != null && a.variacao.getPrecoVenda() != null
                                ? a.variacao.getPrecoVenda() : a.produto.getPrecoVenda(),
                        a.necessario,
                        a.incluido,
                        a.faltando,
                        a.faltandoSeparados,
                        new ArrayList<>(a.pedidosIds)))
                .toList();

        List<String> instrucoesPendentes = montagem.getInstrucoes().stream()
                .filter(i -> !i.isConcluida())
                .map(MontagemInstrucao::getTexto)
                .toList();

        List<SobraRegistro> sobrasRegistros = sobrasRegistros(montagem);
        List<MontagemConferenciaDTO.Sobra> sobras = sobrasRegistros.stream().map(s -> new MontagemConferenciaDTO.Sobra(
                s.pedido().getId(), s.registro().getPedidoProdutoId(), s.registro().getConsignacaoId(), s.registro().getProdutoId(),
                nomeNaConsignacao(montagem, s.registro().getConsignacaoId(), s.registro().getProdutoId()),
                s.registro().getProdutoVariacaoId(), s.quantidade())).toList();
        // pedidos já incluídos que mudaram: com sobra, ou com pendência (item novo, quantidade maior, troca de vínculo)
        Set<Long> itensComRegistro = new HashSet<>();
        for (MontagemItemIncluido r : itemIncluidoRepository.findByMontagemId(montagem.getId())) itensComRegistro.add(r.getPedidoProdutoId());
        Set<Long> alterados = new LinkedHashSet<>();
        sobrasRegistros.forEach(s -> alterados.add(s.pedido().getId()));
        for (ItemPendente p : itensPendentes(montagem)) {
            boolean pedidoJaIncluido = p.pedido().getProdutos().stream().anyMatch(i -> itensComRegistro.contains(i.getId()));
            if (p.pendente() > 0 && pedidoJaIncluido) alterados.add(p.pedido().getId());
        }
        boolean ok = avulsos.isEmpty() && naoSeparados.isEmpty() && instrucoesPendentes.isEmpty() && sobras.isEmpty()
                && linhas.stream().allMatch(l -> l.faltando() == 0);
        return new MontagemConferenciaDTO(ok, linhas, avulsos, naoSeparados, instrucoesPendentes, new ArrayList<>(alterados), sobras);
    }
}
