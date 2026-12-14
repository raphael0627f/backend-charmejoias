package com.manager.app.pedido;

import com.manager.app.pedido.dto.PedidoProdutoRequestDTO;
import com.manager.app.pedido.dto.PedidoRequestDTO;
import com.manager.app.pedido.dto.PedidoContagemDTO;
import com.manager.app.pedido.dto.PedidoResumoDTO;
import com.manager.app.pedido.dto.PedidoStatusLoteRequestDTO;
import com.manager.app.pedido.dto.PedidoStatusLoteResultadoDTO;
import com.manager.app.pedido.dto.PedidoStatusRequestDTO;
import com.manager.app.shared.ModoBusca;
import com.manager.app.shared.specification.SpecificationUtils;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import com.manager.app.produto.ProdutoVariacao;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.shared.TipoItem;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.manager.app.grupo.GrupoService;
import com.manager.app.mostruario.Mostruario;
import com.manager.app.mostruario.MostruarioService;
import com.manager.app.cliente.Cliente;
import com.manager.app.cliente.ClienteService;
import com.manager.app.joia.JoiaService;
import com.manager.app.produto.ProdutoService;
import com.manager.app.usuario.UsuarioResumoMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PedidoService {

    private final PedidoRepository repository;
    private final PedidoProdutoRepository pedidoProdutoRepository;
    private final TransactionTemplate transactionTemplate;
    private final ClienteService clienteService;
    private final com.manager.app.montagem.MontagemMostruarioRepository montagemRepository;
    private final ProdutoService produtoService;
    private final JoiaService joiaService;
    private final GrupoService grupoService;
    private final MostruarioService mostruarioService;
    private final PedidoValidation validation;
    private final UsuarioResumoMapper usuarioResumoMapper;

    public Page<PedidoResumoDTO> findAllResumo(PedidoFiltro filtro, Pageable pageable){
        Page<Pedido> pagina = repository.findAll(montarSpec(filtro), pageable);

        List<Long> ids = pagina.getContent().stream().map(Pedido::getId).toList();
        Map<Long, PedidoTotaisProjecao> totaisPorId = new HashMap<>();
        if (!ids.isEmpty()) {
            for (PedidoTotaisProjecao totais : pedidoProdutoRepository.buscarTotais(ids)) {
                totaisPorId.put(totais.getPedidoId(), totais);
            }
        }

        return pagina.map(pedido -> toResumoDTO(pedido, totaisPorId.get(pedido.getId())));
    }

    public PedidoContagemDTO contar(PedidoFiltro filtro){
        Map<StatusPedido, Long> porStatus = new EnumMap<>(StatusPedido.class);
        Specification<Pedido> baseStatus = montarSpec(filtro.semStatus());
        for (StatusPedido status : StatusPedido.values()) {
            porStatus.put(status, repository.count(SpecificationUtils.and(baseStatus,
                    (root, query, cb) -> cb.equal(root.get("status"), status))));
        }

        Map<CategoriaPedido, Long> porCategoria = new EnumMap<>(CategoriaPedido.class);
        Specification<Pedido> baseCategoria = montarSpec(filtro.semCategoria());
        for (CategoriaPedido categoria : CategoriaPedido.values()) {
            porCategoria.put(categoria, repository.count(SpecificationUtils.and(baseCategoria,
                    (root, query, cb) -> cb.equal(root.get("categoria"), categoria))));
        }
        return new PedidoContagemDTO(porStatus, porCategoria);
    }

    private PedidoResumoDTO toResumoDTO(Pedido pedido, PedidoTotaisProjecao totais){
        PedidoResumoDTO dto = new PedidoResumoDTO();
        dto.setId(pedido.getId());
        if (pedido.getCliente() != null) {
            dto.setClienteId(pedido.getCliente().getId());
            dto.setClienteCodigo(pedido.getCliente().getCodigo());
            dto.setClienteNome(pedido.getCliente().getNome());
            var endereco = pedido.getCliente().getEnderecoPrincipal();
            dto.setCidade(endereco != null ? endereco.getMunicipio() : null);
        }
        if (pedido.getMostruario() != null) {
            dto.setMostruarioId(pedido.getMostruario().getId());
            dto.setMostruarioDescricao(pedido.getMostruario().getDescricao());
        }
        dto.setCategoria(pedido.getCategoria());
        dto.setStatus(pedido.getStatus());
        dto.setTipo(pedido.getTipo());
        dto.setImpresso(pedido.isImpresso());
        dto.setImpressoEm(pedido.getImpressoEm());
        dto.setDataPedido(pedido.getDataPedido());
        dto.setDataEntrega(pedido.getDataEntrega());
        dto.setObservacao(pedido.getObservacao());
        dto.setMotivoCancelamento(pedido.getMotivoCancelamento());
        dto.setItensCount(totais != null ? totais.getItensCount().intValue() : 0);
        dto.setQuantidadeTotal(totais != null ? totais.getQuantidadeTotal() : 0);
        dto.setValorTotal(totais != null ? totais.getValorTotal() : BigDecimal.ZERO);
        dto.setCreatedAt(pedido.getCreatedAt());
        dto.setUpdatedAt(pedido.getUpdatedAt());
        dto.setCreatedBy(usuarioResumoMapper.toResumoDTO(pedido.getCreatedBy()));
        dto.setUpdatedBy(usuarioResumoMapper.toResumoDTO(pedido.getUpdatedBy()));
        return dto;
    }

    private Specification<Pedido> montarSpec(PedidoFiltro f){
        Specification<Pedido> spec = null;

        if (f.busca() != null && !f.busca().isBlank()) {
            String busca = f.busca();
            ModoBusca modo = f.modoBusca();
            Long comoNumero = SpecificationUtils.comoLong(busca);
            spec = SpecificationUtils.and(spec, (root, query, cb) -> {
                var cliente = root.join("cliente", JoinType.LEFT);
                List<Predicate> predicates = new ArrayList<>(List.of(
                        SpecificationUtils.likeIgnoreCase(cb, cliente.get("codigo"), busca, modo),
                        SpecificationUtils.likeIgnoreCase(cb, cliente.get("nome"), busca, modo),
                        SpecificationUtils.likeIgnoreCase(cb, root.get("observacao"), busca, modo)
                ));
                if (comoNumero != null) {
                    predicates.add(cb.equal(root.get("id"), comoNumero));
                }
                return cb.or(predicates.toArray(new Predicate[0]));
            });
        }

        if (f.temCliente() != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> f.temCliente()
                    ? cb.isNotNull(root.get("cliente"))
                    : cb.isNull(root.get("cliente")));
        }
        if (Boolean.TRUE.equals(f.semMontagem())) {
            // mesma regra do vínculo (MontagemMostruarioRepository.findByPedidos_Id): qualquer linha em
            // montagens_mostruario_pedidos conta, inclusive de montagem CANCELADA/CONCLUIDA
            spec = SpecificationUtils.and(spec, (root, query, cb) -> {
                var sub = query.subquery(Long.class);
                var montagem = sub.from(com.manager.app.montagem.MontagemMostruario.class);
                var pedido = montagem.join("pedidos");
                sub.select(montagem.get("id")).where(cb.equal(pedido.get("id"), root.get("id")));
                return cb.not(cb.exists(sub));
            });
        }
        if (f.status() != null && !f.status().isEmpty()) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> root.get("status").in(f.status()));
        }
        if (f.categoria() != null && !f.categoria().isEmpty()) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> root.get("categoria").in(f.categoria()));
        }
        if (f.numero() != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> cb.equal(root.get("id"), f.numero()));
        }
        if (f.clienteCodigo() != null && !f.clienteCodigo().isBlank()) {
            spec = SpecificationUtils.and(spec, (root, query, cb) ->
                    SpecificationUtils.likeIgnoreCase(cb, root.join("cliente").get("codigo"), f.clienteCodigo(), f.modoBusca()));
        }
        if (f.clienteNome() != null && !f.clienteNome().isBlank()) {
            spec = SpecificationUtils.and(spec, (root, query, cb) ->
                    SpecificationUtils.likeIgnoreCase(cb, root.join("cliente").get("nome"), f.clienteNome(), f.modoBusca()));
        }
        if (f.cidade() != null && !f.cidade().isBlank()) {
            // só o endereço principal do cliente conta como "cidade" do pedido
            spec = SpecificationUtils.and(spec, (root, query, cb) -> {
                var endereco = root.join("cliente").join("enderecos");
                return cb.and(
                        cb.isTrue(endereco.get("principal")),
                        SpecificationUtils.likeIgnoreCase(cb, endereco.get("municipio"), f.cidade(), f.modoBusca()));
            });
        }
        if (f.dataEntregaInicio() != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.apartirDe(cb, root.get("dataEntrega"), f.dataEntregaInicio()));
        }
        if (f.dataEntregaFim() != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.ate(cb, root.get("dataEntrega"), f.dataEntregaFim()));
        }
        if (f.criadoInicio() != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.criadoAPartirDe(cb, root.get("createdAt"), f.criadoInicio()));
        }
        if (f.criadoFim() != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.criadoAte(cb, root.get("createdAt"), f.criadoFim()));
        }
        return spec;
    }

    public Pedido findById(Long id){
        return repository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Pedido não encontrado. Id: " + id));
    }

    private void preencherItem(PedidoProduto produto, PedidoProdutoRequestDTO produtoRequest, TipoItem tipo){
        validation.validarItem(tipo, produtoRequest.getProdutoId(), produtoRequest.getJoiaId(), produtoRequest.getProdutoVariacaoId());

        if (tipo == TipoItem.JOIA){
            produto.setDescricao(null);
            produto.setJoia(joiaService.findByIdAndAtivo(produtoRequest.getJoiaId()));
            produto.setProduto(null);
            produto.setProdutoVariacao(null);
            produto.setGrupo(null);
        } else if (!validation.produtoNovo(produtoRequest.getProdutoId())){
            produto.setDescricao(null);
            var produtoEncontrado = produtoService.findByIdAndAtivo(produtoRequest.getProdutoId());
            produto.setProduto(produtoEncontrado);
            produto.setJoia(null);
            produto.setProdutoVariacao(resolverProdutoVariacao(produtoRequest.getProdutoVariacaoId(), produtoEncontrado.getId()));
            produto.setGrupo(null);
        } else {
            produto.setDescricao(produtoRequest.getDescricao());
            produto.setAceitaTrocaVinculo(true);
            produto.setProduto(null);
            produto.setJoia(null);
            produto.setProdutoVariacao(null);
            produto.setGrupo(produtoRequest.getGrupoId() != null
                    ? grupoService.findById(produtoRequest.getGrupoId())
                    : null);
        }
    }

    private ProdutoVariacao resolverProdutoVariacao(Long produtoVariacaoId, java.util.UUID produtoId){
        if (produtoVariacaoId == null) return null;
        ProdutoVariacao variacao = produtoService.findVariacaoById(produtoVariacaoId);
        if (!variacao.getProduto().getId().equals(produtoId)) {
            throw new ItemInvalidoException("A combinação informada não pertence ao produto selecionado.");
        }
        return variacao;
    }

    // id da montagem a que o pedido está vinculado (nulo se não está em nenhuma)
    public Long montagemIdDe(Long pedidoId){
        return montagemRepository.findByPedidos_Id(pedidoId)
                .map(com.manager.app.montagem.MontagemMostruario::getId)
                .orElse(null);
    }

    // pedido sem cliente (avulso) é permitido, como a consignação
    private Cliente resolverCliente(java.util.UUID clienteId){
        return clienteId == null ? null : clienteService.findByIdAndAtivo(clienteId);
    }

    private Mostruario resolverMostruario(Long mostruarioId){
        return mostruarioId == null ? null : mostruarioService.findById(mostruarioId);
    }

    @Transactional
    public Pedido create(PedidoRequestDTO request){
        validation.validarClienteEEntrega(request.getClienteId(), request.getDataEntrega());
        Pedido pedido = new Pedido();

        pedido.setObservacao(request.getObservacao());
        pedido.setDataPedido(request.getDataPedido());
        pedido.setDataEntrega(request.getDataEntrega());
        pedido.setCategoria(request.getCategoria());
        pedido.setStatus(validation.statusInicial(request.getCategoria()));
        pedido.setTipo(request.getTipo());
        pedido.setCliente(resolverCliente(request.getClienteId()));
        pedido.setMostruario(resolverMostruario(request.getMostruarioId()));

        for (PedidoProdutoRequestDTO produtoRequest : request.getProdutosRequest()){
            PedidoProduto produto = new PedidoProduto();

            preencherItem(produto, produtoRequest, request.getTipo());

            produto.setVariacao(produtoRequest.getVariacao());
            produto.setQuantidade(produtoRequest.getQuantidade());
            produto.setPreco(produtoRequest.getPreco());
            pedido.adicionarProduto(produto);
        }

        return repository.saveAndFlush(pedido);
    }

    @Transactional
    public Pedido update(PedidoRequestDTO request){
        Pedido pedidoUpdate = this.findById(request.getId());
        validation.validarEdicao(pedidoUpdate);

        if (pedidoUpdate.getCategoria() != request.getCategoria()) {
            throw new ItemInvalidoException("A categoria do pedido não pode ser alterada. Id: " + pedidoUpdate.getId());
        }

        validation.validarClienteEEntrega(request.getClienteId(), request.getDataEntrega());
        // pedido sem cliente/data vinculado a uma montagem recebe esses dados da montagem ao concluí-la:
        // não dá pra informá-los na mão enquanto estiver vinculado
        boolean incluiCliente = pedidoUpdate.getCliente() == null && request.getClienteId() != null;
        boolean incluiEntrega = pedidoUpdate.getDataEntrega() == null && request.getDataEntrega() != null;
        if ((incluiCliente || incluiEntrega) && montagemRepository.findByPedidos_Id(pedidoUpdate.getId()).isPresent()) {
            throw new ItemInvalidoException("O pedido " + pedidoUpdate.getId()
                    + " está vinculado a uma montagem. O cliente e a data de entrega serão preenchidos com os da montagem ao concluí-la.");
        }

        // editou, então o que foi impresso antes pode estar desatualizado
        pedidoUpdate.setImpresso(false);
        pedidoUpdate.setImpressoEm(null);

        pedidoUpdate.setObservacao(request.getObservacao());
        pedidoUpdate.setDataPedido(request.getDataPedido());
        pedidoUpdate.setDataEntrega(request.getDataEntrega());
        pedidoUpdate.setTipo(request.getTipo());
        pedidoUpdate.setCliente(resolverCliente(request.getClienteId()));
        pedidoUpdate.setMostruario(resolverMostruario(request.getMostruarioId()));

        List<PedidoProduto> produtosAtuais = new ArrayList<>(pedidoUpdate.getProdutos());

        for (PedidoProdutoRequestDTO produtoRequest : request.getProdutosRequest()){
            PedidoProduto produtoExistente = null;

            if (produtoRequest.getId() != null) {
                for (PedidoProduto produto : pedidoUpdate.getProdutos()){
                    if (produtoRequest.getId().equals(produto.getId())) {
                        produtoExistente = produto;
                        break;
                    }
                }
            }

            for (PedidoProduto produto : produtoExistente != null ? List.<PedidoProduto>of() : pedidoUpdate.getProdutos()){
                Long variacaoAtualId = produto.getProdutoVariacao() != null ? produto.getProdutoVariacao().getId() : null;
                boolean mesmaVariacao = Objects.equals(variacaoAtualId, produtoRequest.getProdutoVariacaoId());
                boolean mesmoProduto = produto.getProduto() != null && produto.getProduto().getId().equals(produtoRequest.getProdutoId()) && mesmaVariacao;
                boolean mesmaJoia = produto.getJoia() != null && produto.getJoia().getId().equals(produtoRequest.getJoiaId());
                if (mesmoProduto || mesmaJoia) {
                    produtoExistente = produto;
                    break;
                }
            }

            if(produtoExistente != null){
                if (produtoExistente.getProduto() == null && produtoExistente.getJoia() == null) {
                    // item avulso: mantém (e atualiza) descrição e grupo em vez de zerar
                    produtoExistente.setDescricao(produtoRequest.getDescricao());
                    produtoExistente.setGrupo(produtoRequest.getGrupoId() != null
                            ? grupoService.findById(produtoRequest.getGrupoId())
                            : null);
                } else {
                    produtoExistente.setDescricao(null);
                }

                if (!Objects.equals(produtoExistente.getVariacao(), produtoRequest.getVariacao())) {
                    produtoExistente.setVariacao(produtoRequest.getVariacao());
                }

                if (!Objects.equals(produtoExistente.getQuantidade(), produtoRequest.getQuantidade())) {
                    int jaCancelada = produtoExistente.getQuantidadeCancelada() != null ? produtoExistente.getQuantidadeCancelada() : 0;
                    if (produtoRequest.getQuantidade() < jaCancelada) {
                        throw new ItemInvalidoException("A quantidade não pode ser menor que a já cancelada (" + jaCancelada + ") do item.");
                    }
                    produtoExistente.setQuantidade(produtoRequest.getQuantidade());
                }

                if (produtoExistente.getPreco() == null || produtoExistente.getPreco().compareTo(produtoRequest.getPreco()) != 0) {
                    produtoExistente.setPreco(produtoRequest.getPreco());
                }

                produtosAtuais.remove(produtoExistente);
            } else {
                PedidoProduto novoProduto = new PedidoProduto();

                preencherItem(novoProduto, produtoRequest, request.getTipo());

                novoProduto.setVariacao(produtoRequest.getVariacao());
                novoProduto.setQuantidade(produtoRequest.getQuantidade());
                novoProduto.setPreco(produtoRequest.getPreco());
                pedidoUpdate.adicionarProduto(novoProduto);
            }
        }

        for (PedidoProduto removerProduto : produtosAtuais) {
            pedidoUpdate.removerProduto(removerProduto);
        }
        return pedidoUpdate;
    }

    // cada pedido roda na própria transação: um que falha na validação não derruba os outros do lote
    public List<PedidoStatusLoteResultadoDTO> updateStatusLote(PedidoStatusLoteRequestDTO request){
        List<PedidoStatusLoteResultadoDTO> resultados = new ArrayList<>();
        for (Long id : new java.util.LinkedHashSet<>(request.getIds())) {
            try {
                PedidoStatusRequestDTO unitario = new PedidoStatusRequestDTO();
                unitario.setId(id);
                unitario.setStatus(request.getStatus());
                transactionTemplate.executeWithoutResult(tx -> {
                    Pedido pedido = updateStatus(unitario);
                    if (request.isImprimir()) {
                        pedido.setImpresso(true);
                        pedido.setImpressoEm(java.time.LocalDateTime.now());
                    }
                });
                resultados.add(new PedidoStatusLoteResultadoDTO(id, true, null));
            } catch (RuntimeException e) {
                resultados.add(new PedidoStatusLoteResultadoDTO(id, false, e.getMessage()));
            }
        }
        return resultados;
    }

    @Transactional
    public Pedido updateStatus(PedidoStatusRequestDTO statusRequest){
        // lock pessimista: dois cliques/usuários mudando o status do mesmo pedido não furam a regra de transição
        Pedido pedido = repository.findByIdForUpdate(statusRequest.getId())
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pedido não encontrado. Id: " + statusRequest.getId()));
        validation.validarTransicao(pedido.getId(), pedido.getStatus(), statusRequest.getStatus());
        if (statusRequest.getStatus() == StatusPedido.REVISAO) {
            // pedido de montagem já concluída/cancelada não volta para revisão (a montagem está congelada)
            montagemRepository.findByPedidos_Id(pedido.getId())
                    .filter(m -> m.getStatus() == com.manager.app.montagem.StatusMontagem.CONCLUIDA || m.getStatus() == com.manager.app.montagem.StatusMontagem.CANCELADA)
                    .ifPresent(m -> { throw new ItemInvalidoException("O pedido " + pedido.getId()
                            + " pertence à montagem " + m.getId() + ", que está " + m.getStatus() + ", e não pode entrar em revisão."); });
        }
        if (statusRequest.getStatus() == StatusPedido.SEPARADO) {
            validation.validarTodosSeparados(pedido);
        }
        if (statusRequest.getStatus() == StatusPedido.ENVIADO) {
            validation.validarEnvio(pedido);
        }
        pedido.setStatus(statusRequest.getStatus());
        return pedido;
    }

    // REVISAO: inclui itens no pedido (só acrescenta; nunca remove nem altera o que existe, exceto somar a quantidade de item igual).
    // Os itens novos entram como "não separado"; o pedido precisa ser separado de novo antes de concluir a revisão
    @Transactional
    public Pedido incluirItens(Long pedidoId, List<PedidoProdutoRequestDTO> itens){
        Pedido pedido = repository.findByIdForUpdate(pedidoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pedido não encontrado. Id: " + pedidoId));
        validation.validarRevisao(pedido);
        if (itens == null || itens.isEmpty()) {
            throw new ItemInvalidoException("Informe ao menos um item para incluir no pedido.");
        }
        for (PedidoProdutoRequestDTO req : itens) {
            if (req.getQuantidade() == null || req.getQuantidade() <= 0) {
                throw new ItemInvalidoException("A quantidade deve ser maior que zero.");
            }
            if (req.getPreco() == null || req.getPreco().signum() < 0) {
                throw new ItemInvalidoException("O preço não pode ser negativo.");
            }
            PedidoProduto igual = pedido.getProdutos().stream()
                    .filter(i -> i.getProduto() != null && req.getProdutoId() != null && i.getProduto().getId().equals(req.getProdutoId()))
                    .filter(i -> Objects.equals(i.getProdutoVariacao() != null ? i.getProdutoVariacao().getId() : null, req.getProdutoVariacaoId()))
                    .filter(i -> i.getPreco() != null && i.getPreco().compareTo(req.getPreco()) == 0)
                    .findFirst().orElse(null);
            if (igual != null) {
                igual.setQuantidade(igual.getQuantidade() + req.getQuantidade());
                igual.setSeparado(false);
            } else {
                PedidoProduto novo = new PedidoProduto();
                preencherItem(novo, req, pedido.getTipo());
                novo.setVariacao(req.getVariacao());
                novo.setQuantidade(req.getQuantidade());
                novo.setPreco(req.getPreco());
                novo.setSeparado(false);
                pedido.adicionarProduto(novo);
            }
        }
        pedido.setImpresso(false);
        pedido.setImpressoEm(null);
        return pedido;
    }

    // REVISAO: altera a quantidade DISPONÍVEL (quantidade - cancelada) de um item. Aumentar soma à quantidade; reduzir é um cancelamento
    // parcial (mantém o item rastreável e exige motivo). Zerar não é aqui: use o cancelamento do item. Preço não muda. O item volta a "não separado"
    @Transactional
    public Pedido alterarQuantidadeItem(Long pedidoId, Long itemId, Integer novaDisponivel, String motivo){
        Pedido pedido = repository.findByIdForUpdate(pedidoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pedido não encontrado. Id: " + pedidoId));
        validation.validarRevisao(pedido);
        PedidoProduto item = pedido.getProdutos().stream()
                .filter(produto -> produto.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Item não encontrado no pedido. Id: " + itemId));
        int cancelada = item.getQuantidadeCancelada() != null ? item.getQuantidadeCancelada() : 0;
        int atual = item.getQuantidade() - cancelada;
        if (atual <= 0) {
            throw new ItemInvalidoException("O item " + item.getId() + " está totalmente cancelado e não pode ter a quantidade alterada.");
        }
        if (novaDisponivel == null || novaDisponivel <= 0) {
            throw new ItemInvalidoException("A quantidade deve ser maior que zero. Para retirar o item por completo, cancele o item"
                    + (pedido.getStatus() == StatusPedido.REVISAO ? " (em revisão, não é possível cancelar o último item do pedido)." : "."));
        }
        if (novaDisponivel == atual) {
            return pedido;
        }
        if (novaDisponivel > atual) {
            item.setQuantidade(item.getQuantidade() + (novaDisponivel - atual));
        } else {
            if (motivo == null || motivo.trim().length() < MOTIVO_CANCELAMENTO_TAMANHO_MINIMO) {
                throw new ItemInvalidoException("Para reduzir a quantidade, informe o motivo com ao menos " + MOTIVO_CANCELAMENTO_TAMANHO_MINIMO + " caracteres.");
            }
            item.setQuantidadeCancelada(cancelada + (atual - novaDisponivel));
            item.setMotivoCancelamento(motivo.trim());
        }
        item.setSeparado(false);
        pedido.setImpresso(false);
        pedido.setImpressoEm(null);
        return pedido;
    }

    // marca/desmarca um item como já separado (lista de separação) - não mexe na impressão
    @Transactional
    public Pedido marcarItemSeparado(Long pedidoId, Long itemId, boolean separado){
        Pedido pedido = repository.findByIdForUpdate(pedidoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pedido não encontrado. Id: " + pedidoId));
        validation.validarMarcacaoSeparado(pedido);

        PedidoProduto item = pedido.getProdutos().stream()
                .filter(produto -> produto.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Item não encontrado no pedido. Id: " + itemId));
        if (separado) {
            validation.validarItemVinculado(pedido, item);
        }
        item.setSeparado(separado);
        return pedido;
    }

    // vincula um item avulso a um produto cadastrado (obrigatório na separação): o item passa a apontar
    // para o produto/variação e o grupo passa a vir do produto; a descrição digitada continua guardada
    @Transactional
    public Pedido vincularProdutoItem(Long pedidoId, Long itemId, java.util.UUID produtoId, Long produtoVariacaoId, Integer quantidade){
        Pedido pedido = repository.findByIdForUpdate(pedidoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pedido não encontrado. Id: " + pedidoId));

        PedidoProduto item = pedido.getProdutos().stream()
                .filter(produto -> produto.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Item não encontrado no pedido. Id: " + itemId));
        validation.validarVinculoProduto(pedido, item);

        var produto = produtoService.findByIdAndAtivo(produtoId);
        ProdutoVariacao variacao = resolverProdutoVariacao(produtoVariacaoId, produto.getId());
        if (variacao != null && !variacao.isAtivo()) {
            throw new ItemInvalidoException("A variação informada está inativa. Id: " + variacao.getId());
        }
        boolean temVariacoesAtivas = produto.getVariacoes().stream().anyMatch(ProdutoVariacao::isAtivo);
        if (variacao == null && temVariacoesAtivas) {
            throw new ItemInvalidoException("Informe a variação do produto " + produto.getNome());
        }

        int cancelada = item.getQuantidadeCancelada() != null ? item.getQuantidadeCancelada() : 0;
        int disponivel = item.getQuantidade() - cancelada;
        if (disponivel <= 0) {
            throw new ItemInvalidoException("O item " + item.getId() + " está totalmente cancelado e não pode ser vinculado a um produto.");
        }
        int quantidadeVinculo = quantidade != null ? quantidade : disponivel;
        if (quantidadeVinculo < 1 || quantidadeVinculo > disponivel) {
            throw new ItemInvalidoException("A quantidade a vincular deve estar entre 1 e " + disponivel);
        }

        if (quantidadeVinculo == disponivel && cancelada == 0) {
            // todas as unidades vão para o produto: o próprio item é vinculado
            boolean trocou = item.getProduto() != null;
            item.setProduto(produto);
            item.setProdutoVariacao(variacao);
            item.setGrupo(null);
            item.setAceitaTrocaVinculo(true);
            if (trocou) {
                // o produto mudou: o que já havia sido separado não vale mais, precisa separar de novo
                item.setSeparado(false);
            }
            return pedido;
        }

        // só parte das unidades: o item é dividido. Uma linha nova leva a quantidade vinculada ao produto e o
        // item original fica com o restante (ainda avulso, ou com o produto anterior). O valor total do pedido
        // não muda, pois o preço unitário é o mesmo. Unidades já canceladas ficam no item original
        PedidoProduto vinculado = new PedidoProduto();
        vinculado.setDescricao(item.getDescricao());
        vinculado.setVariacao(item.getVariacao());
        vinculado.setPreco(item.getPreco());
        vinculado.setQuantidade(quantidadeVinculo);
        vinculado.setQuantidadeCancelada(0);
        vinculado.setSeparado(false);
        vinculado.setProduto(produto);
        vinculado.setProdutoVariacao(variacao);
        vinculado.setGrupo(null);
        vinculado.setAceitaTrocaVinculo(true);
        item.setQuantidade(item.getQuantidade() - quantidadeVinculo);
        // a sobra ainda precisa ser vinculada: o que estava separado deixa de valer
        item.setSeparado(false);
        pedido.adicionarProduto(vinculado);
        return pedido;
    }

    private static final int MOTIVO_CANCELAMENTO_TAMANHO_MINIMO = 5;

    // cancelamento do pedido inteiro - igual ao padrão de nota fiscal: exige um motivo com no mínimo 5
    // caracteres e respeita a mesma máquina de transição de status (não dá pra cancelar um pedido ENVIADO)
    @Transactional
    public Pedido cancelar(Long id, String motivo){
        if (motivo == null || motivo.trim().length() < MOTIVO_CANCELAMENTO_TAMANHO_MINIMO) {
            throw new ItemInvalidoException("O motivo do cancelamento deve ter ao menos " + MOTIVO_CANCELAMENTO_TAMANHO_MINIMO + " caracteres.");
        }
        Pedido pedido = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pedido não encontrado. Id: " + id));
        validation.validarTransicao(pedido.getId(), pedido.getStatus(), StatusPedido.CANCELADO);
        pedido.setStatus(StatusPedido.CANCELADO);
        pedido.setMotivoCancelamento(motivo.trim());
        return pedido;
    }

    // cancelamento parcial/total de um item: não remove o item, só marca a quantidade cancelada (soma com
    // o que já tinha sido cancelado antes) - o item continua aparecendo no pedido e nos relatórios, com a
    // quantidade cancelada visível
    @Transactional
    public Pedido cancelarItem(Long pedidoId, Long itemId, Integer quantidade, String motivo){
        if (motivo == null || motivo.trim().length() < MOTIVO_CANCELAMENTO_TAMANHO_MINIMO) {
            throw new ItemInvalidoException("O motivo do cancelamento deve ter ao menos " + MOTIVO_CANCELAMENTO_TAMANHO_MINIMO + " caracteres.");
        }

        Pedido pedido = repository.findByIdForUpdate(pedidoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pedido não encontrado. Id: " + pedidoId));
        validation.validarCancelamentoItem(pedido);

        PedidoProduto item = pedido.getProdutos().stream()
                .filter(produto -> produto.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Item não encontrado no pedido. Id: " + itemId));

        int jaCancelada = item.getQuantidadeCancelada() != null ? item.getQuantidadeCancelada() : 0;
        int disponivel = item.getQuantidade() - jaCancelada;
        if (quantidade == null || quantidade <= 0 || quantidade > disponivel) {
            throw new ItemInvalidoException("A quantidade a cancelar deve ser maior que zero e no máximo " + disponivel);
        }

        // em revisão o pedido não pode ser cancelado (nem por esta via): recusa cancelar o último item disponível
        if (pedido.getStatus() == StatusPedido.REVISAO) {
            int restante = pedido.getProdutos().stream().mapToInt(p -> {
                int c = p.getQuantidadeCancelada() != null ? p.getQuantidadeCancelada() : 0;
                return p.getQuantidade() - c;
            }).sum() - quantidade;
            if (restante <= 0) {
                throw new ItemInvalidoException("Não é possível cancelar o último item de um pedido em revisão. Conclua a revisão e cancele o pedido.");
            }
        }

        item.setQuantidadeCancelada(jaCancelada + quantidade);
        item.setMotivoCancelamento(motivo.trim());

        // o que foi impresso antes não reflete mais o cancelamento
        pedido.setImpresso(false);
        pedido.setImpressoEm(null);

        // sem nenhum item disponível o pedido não faz mais sentido: cancela o pedido junto
        boolean todosCancelados = pedido.getProdutos().stream().allMatch(produto -> {
            int cancelada = produto.getQuantidadeCancelada() != null ? produto.getQuantidadeCancelada() : 0;
            return produto.getQuantidade() - cancelada <= 0;
        });
        if (todosCancelados) {
            pedido.setStatus(StatusPedido.CANCELADO);
            pedido.setMotivoCancelamento("Todos os itens foram cancelados. Último motivo: " + motivo.trim());
        }
        return pedido;
    }
}
