package com.manager.app.montagem;

import com.manager.app.cliente.ClienteService;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.consignacao.ConsignacaoItemAdicionar;
import com.manager.app.consignacao.ConsignacaoRepository;
import com.manager.app.pedido.PedidoRepository;
import com.manager.app.pedido.StatusPedido;
import com.manager.app.consignacao.dto.ConsignacaoRequestDTO;
import com.manager.app.montagem.dto.MontagemConferenciaDTO;
import com.manager.app.montagem.dto.MontagemDesvinculoDTOs;
import com.manager.app.montagem.dto.MontagemInstrucaoRequestDTO;
import com.manager.app.pedido.dto.PedidoRequestDTO;
import com.manager.app.pedido.dto.PedidoStatusRequestDTO;
import com.manager.app.shared.exception.ItemInvalidoException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import com.manager.app.pedido.Pedido;
import com.manager.app.pedido.PedidoService;
import com.manager.app.montagem.dto.MontagemRequestDTO;
import com.manager.app.montagem.dto.MontagemResumoDTO;
import com.manager.app.mostruario.Mostruario;
import com.manager.app.mostruario.MostruarioService;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.ModoBusca;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.shared.specification.SpecificationUtils;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MontagemMostruarioService {

    private final MontagemMostruarioRepository repository;
    private final MontagemValidation validation;
    private final ClienteService clienteService;
    private final MostruarioService mostruarioService;
    private final UsuarioAuditorAware auditorAware;
    private final ConsignacaoService consignacaoService;
    private final PedidoService pedidoService;
    private final Validator validator;
    private final MontagemConferencia conferencia;
    private final ConsignacaoRepository consignacaoRepository;
    private final PedidoRepository pedidoRepository;
    private final MontagemItemIncluidoRepository itemIncluidoRepository;
    private final com.manager.app.preacerto.PreAcertoConsignacaoRepository preAcertoRepository;

    // preenche, para a página inteira da listagem, as quantidades de consignações/pedidos e o andamento
    // (uma consulta de agregação por item, nunca carregando as listas de cada montagem)
    public void preencherResumos(List<MontagemResumoDTO> resumos){
        List<Long> ids = resumos.stream().map(MontagemResumoDTO::getId).toList();
        if (ids.isEmpty()) return;

        Map<Long, Integer> consignacoes = contarConsignacoes(ids);
        Map<Long, MontagemProgressoProjecao> pedidos = indexar(repository.progressoPedidos(ids));
        Map<Long, MontagemProgressoProjecao> instrucoes = indexar(repository.progressoInstrucoes(ids));
        Map<Long, Integer> necessarios = repository.necessarioDosPedidos(ids).stream()
                .collect(Collectors.toMap(MontagemContagemProjecao::getMontagemId, c -> c.getTotal().intValue()));
        Map<Long, Integer> incluidos = itemIncluidoRepository.somarIncluidos(ids).stream()
                .collect(Collectors.toMap(MontagemContagemProjecao::getMontagemId, c -> c.getTotal().intValue()));

        for (MontagemResumoDTO dto : resumos) {
            Long id = dto.getId();
            MontagemProgressoProjecao ped = pedidos.get(id);
            MontagemProgressoProjecao ins = instrucoes.get(id);
            dto.setQuantidadeConsignacoes(consignacoes.getOrDefault(id, 0));
            dto.setQuantidadePedidos(ped != null ? ped.getTotal().intValue() : 0);
            dto.setPedidosSeparados(ped != null ? ped.getConcluidos().intValue() : 0);
            dto.setInstrucoesTotal(ins != null ? ins.getTotal().intValue() : 0);
            dto.setInstrucoesConcluidas(ins != null ? ins.getConcluidos().intValue() : 0);
            int necessario = necessarios.getOrDefault(id, 0);
            dto.setProdutosNecessarios(necessario);
            dto.setProdutosIncluidos(Math.min(incluidos.getOrDefault(id, 0), necessario));
            dto.setAndamento(calcularAndamento(dto));
        }
    }

    private static Map<Long, MontagemProgressoProjecao> indexar(List<MontagemProgressoProjecao> linhas){
        return linhas.stream().collect(Collectors.toMap(MontagemProgressoProjecao::getMontagemId, l -> l));
    }

    // média das partes que existem (instruções feitas, pedidos separados, produtos incluídos); concluída = 100,
    // cancelada = sem andamento
    private static Integer calcularAndamento(MontagemResumoDTO dto){
        if (dto.getStatus() == StatusMontagem.CANCELADA) return null;
        if (dto.getStatus() == StatusMontagem.CONCLUIDA) return 100;
        List<Double> partes = new ArrayList<>();
        if (dto.getInstrucoesTotal() > 0) partes.add((double) dto.getInstrucoesConcluidas() / dto.getInstrucoesTotal());
        if (dto.getQuantidadePedidos() > 0) partes.add((double) dto.getPedidosSeparados() / dto.getQuantidadePedidos());
        if (dto.getProdutosNecessarios() > 0) partes.add((double) dto.getProdutosIncluidos() / dto.getProdutosNecessarios());
        if (partes.isEmpty()) return 0;
        return (int) Math.round(partes.stream().mapToDouble(Double::doubleValue).average().orElse(0) * 100);
    }

    // quantidades de consignações/pedidos por montagem para a listagem (uma consulta cada, para a página inteira)
    public Map<Long, Integer> contarConsignacoes(List<Long> ids){
        return ids.isEmpty() ? Map.of() : repository.contarConsignacoes(ids).stream()
                .collect(Collectors.toMap(MontagemContagemProjecao::getMontagemId, c -> c.getTotal().intValue()));
    }

    public Map<Long, Integer> contarPedidos(List<Long> ids){
        return ids.isEmpty() ? Map.of() : repository.contarPedidos(ids).stream()
                .collect(Collectors.toMap(MontagemContagemProjecao::getMontagemId, c -> c.getTotal().intValue()));
    }

    public Page<MontagemMostruario> findAll(String busca, ModoBusca modoBusca, List<StatusMontagem> status, List<Long> mostruarioIds, UUID clienteId,
                                            LocalDate dataEntregaDe, LocalDate dataEntregaAte, Pageable pageable){
        Specification<MontagemMostruario> spec = null;
        if (busca != null && !busca.isBlank()) {
            spec = SpecificationUtils.and(spec, comBusca(busca, modoBusca));
        }
        // filtros cumulativos: cada um aceita vários valores (OU dentro do filtro) e todos se combinam (E entre filtros)
        if (status != null && !status.isEmpty()) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> root.get("status").in(status));
        }
        if (mostruarioIds != null && !mostruarioIds.isEmpty()) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> root.get("mostruario").get("id").in(mostruarioIds));
        }
        if (clienteId != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> cb.equal(root.get("cliente").get("id"), clienteId));
        }
        if (dataEntregaDe != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.apartirDe(cb, root.get("dataEntrega"), dataEntregaDe));
        }
        if (dataEntregaAte != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.ate(cb, root.get("dataEntrega"), dataEntregaAte));
        }
        return repository.findAll(spec, pageable);
    }

    // busca por número da montagem e código/nome do cliente; o mostruário tem filtro próprio (mostruarioId)
    private Specification<MontagemMostruario> comBusca(String busca, ModoBusca modoBusca){
        Long comoNumero = SpecificationUtils.comoLong(busca);
        return (root, query, cb) -> {
            var cliente = root.join("cliente", JoinType.LEFT);
            List<Predicate> predicates = new ArrayList<>(List.of(
                    SpecificationUtils.likeIgnoreCase(cb, cliente.get("codigo"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, cliente.get("nome"), busca, modoBusca)
            ));
            if (comoNumero != null) {
                predicates.add(cb.equal(root.get("id"), comoNumero));
            }
            return cb.or(predicates.toArray(new Predicate[0]));
        };
    }

    public MontagemMostruario findById(Long id){
        return repository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Montagem não encontrada. Id: " + id));
    }

    private Mostruario resolverMostruario(Long mostruarioId){
        return mostruarioId == null ? null : mostruarioService.findById(mostruarioId);
    }

    // mantém as instruções enviadas (com id = existentes, preservando se já foram feitas), cria as novas e remove as que
    // não vieram; a ordem é a da lista enviada
    private void sincronizarInstrucoes(MontagemMostruario montagem, List<MontagemInstrucaoRequestDTO> enviadas){
        Map<Long, MontagemInstrucao> atuais = montagem.getInstrucoes().stream()
                .collect(Collectors.toMap(MontagemInstrucao::getId, i -> i));
        List<MontagemInstrucao> resultado = new ArrayList<>();
        int ordem = 0;
        for (MontagemInstrucaoRequestDTO dto : enviadas != null ? enviadas : List.<MontagemInstrucaoRequestDTO>of()) {
            if (dto.getTexto() == null || dto.getTexto().isBlank()) continue;
            MontagemInstrucao instrucao = null;
            if (dto.getId() != null) {
                instrucao = atuais.get(dto.getId());
                if (instrucao == null) {
                    throw new ObjetoNaoEncontradoException("A instrução " + dto.getId() + " não pertence à montagem " + montagem.getId());
                }
            }
            if (instrucao == null) {
                instrucao = new MontagemInstrucao();
                instrucao.setMontagem(montagem);
            }
            instrucao.setTexto(dto.getTexto().trim());
            instrucao.setOrdem(ordem++);
            resultado.add(instrucao);
        }
        montagem.getInstrucoes().clear();
        montagem.getInstrucoes().addAll(resultado);
    }

    // ao criar a montagem, vincula sozinho (sem perguntar) as consignações e os pedidos do mesmo cliente e da mesma data
    // de entrega: consignação só se ainda não confirmada, pedido só se não cancelado, e nunca o que já está em outra montagem
    private void vincularExistentesDoCliente(MontagemMostruario montagem){
        UUID clienteId = montagem.getCliente().getId();
        LocalDate dataEntrega = montagem.getDataEntrega();

        for (Consignacao consignacao : consignacaoRepository.findByCliente_IdAndDataEntregaAndConfirmadaFalseAndCanceladaFalse(clienteId, dataEntrega)) {
            if (repository.findByConsignacoes_Id(consignacao.getId()).isEmpty()) {
                montagem.getConsignacoes().add(consignacao);
            }
        }
        for (Pedido pedido : pedidoRepository.findByCliente_IdAndDataEntregaAndStatusNot(clienteId, dataEntrega, StatusPedido.CANCELADO)) {
            if (repository.findByPedidos_Id(pedido.getId()).isEmpty()) {
                montagem.getPedidos().add(pedido);
            }
        }
    }

    // marcar/desmarcar uma instrução como feita: não depende de salvar o formulário da montagem
    @Transactional
    public MontagemMostruario marcarInstrucao(Long montagemId, Long instrucaoId, boolean concluida){
        MontagemMostruario montagem = this.findById(montagemId);
        validation.validarEditavel(montagem);
        MontagemInstrucao instrucao = montagem.getInstrucoes().stream()
                .filter(i -> i.getId().equals(instrucaoId))
                .findFirst()
                .orElseThrow(() -> new ObjetoNaoEncontradoException("A instrução " + instrucaoId + " não pertence à montagem " + montagemId));
        instrucao.setConcluida(concluida);
        instrucao.setConcluidaEm(concluida ? LocalDateTime.now() : null);
        instrucao.setConcluidaPor(concluida ? auditorAware.getCurrentAuditor().orElse(null) : null);
        return montagem;
    }

    // Regra "uma montagem em andamento por cliente" sem índice único (há duplicidades legadas): a checagem + o insert
    // não são atômicos, então dois pedidos simultâneos para o mesmo cliente passariam os dois. O advisory lock
    // transacional (por cliente) serializa esses pedidos: o segundo espera o commit/rollback do primeiro e só então
    // consulta. No READ COMMITTED (padrão do Postgres) cada comando enxerga o que já foi commitado quando começa,
    // então a consulta feita DEPOIS de obter o lock já vê a montagem criada pelo primeiro. O lock é liberado sozinho
    // no fim da transação; clientes diferentes não se bloqueiam, e cada operação trava um único cliente (sem deadlock).
    private void bloquearMontagensDoCliente(UUID clienteId){
        repository.bloquearMontagensDoCliente(clienteId);
    }

    @Transactional
    public MontagemMostruario create(MontagemRequestDTO request){
        bloquearMontagensDoCliente(request.getClienteId());
        validation.validarSemMontagemEmAndamento(
                repository.findFirstByCliente_IdAndStatusInOrderById(request.getClienteId(), MontagemValidation.STATUS_EM_ANDAMENTO));
        MontagemMostruario montagem = new MontagemMostruario();
        montagem.setCliente(clienteService.findByIdAndAtivo(request.getClienteId()));
        montagem.setMostruario(resolverMostruario(request.getMostruarioId()));
        sincronizarInstrucoes(montagem, request.getInstrucoes());
        montagem.setDataEntrega(request.getDataEntrega());
        montagem.setStatus(StatusMontagem.ABERTA);
        MontagemMostruario salva = repository.save(montagem);
        vincularExistentesDoCliente(salva);
        return salva;
    }

    @Transactional
    public MontagemMostruario update(MontagemRequestDTO request){
        MontagemMostruario montagem = this.findById(request.getId());
        validation.validarEditavel(montagem);
        if (!montagem.getCliente().getId().equals(request.getClienteId())) {
            bloquearMontagensDoCliente(request.getClienteId());
        }
        validation.validarTrocaCliente(montagem, request.getClienteId(),
                repository.findFirstByCliente_IdAndStatusInAndIdNotOrderById(request.getClienteId(), MontagemValidation.STATUS_EM_ANDAMENTO, montagem.getId()));

        if (!montagem.getCliente().getId().equals(request.getClienteId())) {
            montagem.setCliente(clienteService.findByIdAndAtivo(request.getClienteId()));
        }
        montagem.setMostruario(resolverMostruario(request.getMostruarioId()));
        sincronizarInstrucoes(montagem, request.getInstrucoes());
        montagem.setDataEntrega(request.getDataEntrega());
        return montagem;
    }

    @Transactional
    public void delete(Long id){
        MontagemMostruario montagem = this.findById(id);
        validation.validarExclusao(montagem);
        repository.delete(montagem);
    }

    // desvincular só tira o item da lista da montagem; a consignação/pedido em si não é alterado
    @Transactional
    public MontagemMostruario vincularConsignacao(Long montagemId, Long consignacaoId){
        MontagemMostruario montagem = this.findById(montagemId);
        Consignacao consignacao = consignacaoService.findById(consignacaoId);
        validation.validarVinculoConsignacao(montagem, consignacao, repository.findByConsignacoes_Id(consignacaoId));
        montagem.getConsignacoes().add(consignacao);
        return montagem;
    }

    @Transactional
    public MontagemMostruario desvincularConsignacao(Long montagemId, Long consignacaoId){
        MontagemMostruario montagem = this.findById(montagemId);
        validation.validarEditavel(montagem);
        if (!montagem.getConsignacoes().removeIf(c -> c.getId().equals(consignacaoId))) {
            throw new ObjetoNaoEncontradoException("A consignação " + consignacaoId + " não está vinculada à montagem " + montagemId);
        }
        return montagem;
    }

    @Transactional
    public MontagemMostruario vincularPedido(Long montagemId, Long pedidoId){
        MontagemMostruario montagem = this.findById(montagemId);
        Pedido pedido = pedidoService.findById(pedidoId);
        validation.validarVinculoPedido(montagem, pedido, repository.findByPedidos_Id(pedidoId));
        montagem.getPedidos().add(pedido);
        return montagem;
    }

    // plano do desvínculo: o que o pedido incluiu nas consignações (só o que está registrado e ainda existe), o que não dá para retirar
    // automaticamente (registro anterior à identificação do produto) e os bloqueios. Não altera nada
    private record Plano(Pedido pedido, List<MontagemItemIncluido> registrosDoPedido, List<MontagemDesvinculoDTOs.Retirado> retirados,
                         List<MontagemDesvinculoDTOs.NaoRetirado> naoRetirados, List<String> bloqueios) {
    }

    private Plano planejarDesvinculo(MontagemMostruario montagem, Long pedidoId){
        Pedido pedido = montagem.getPedidos().stream().filter(p -> p.getId().equals(pedidoId)).findFirst()
                .orElseThrow(() -> new ObjetoNaoEncontradoException("O pedido " + pedidoId + " não está vinculado à montagem " + montagem.getId()));
        Set<Long> itensDoPedido = pedido.getProdutos().stream().map(com.manager.app.pedido.PedidoProduto::getId).collect(Collectors.toSet());
        List<String> bloqueios = new ArrayList<>();
        if (montagem.getStatus() == StatusMontagem.CONCLUIDA || montagem.getStatus() == StatusMontagem.CANCELADA) {
            bloqueios.add("A montagem " + montagem.getId() + " está " + montagem.getStatus() + " e não pode ser alterada.");
        }
        Map<Long, Consignacao> consignacoes = new java.util.HashMap<>();
        montagem.getConsignacoes().forEach(c -> consignacoes.put(c.getId(), c));

        List<MontagemItemIncluido> registrosDoPedido = itemIncluidoRepository.findByMontagemId(montagem.getId()).stream()
                .filter(r -> itensDoPedido.contains(r.getPedidoProdutoId())).toList();
        Map<String, MontagemDesvinculoDTOs.Retirado> agrupado = new java.util.LinkedHashMap<>();
        List<MontagemDesvinculoDTOs.NaoRetirado> naoRetirados = new ArrayList<>();
        for (var r : conferencia.registrosValidos(montagem, false)) {
            var registro = r.registro();
            if (!itensDoPedido.contains(registro.getPedidoProdutoId())) continue;
            if (r.legado()) {
                int quantidade = registro.getQuantidade() != null ? registro.getQuantidade() : 0;
                if (quantidade > 0) {
                    naoRetirados.add(new MontagemDesvinculoDTOs.NaoRetirado(registro.getPedidoProdutoId(), registro.getConsignacaoId(),
                            descricaoDoItem(pedido, registro.getPedidoProdutoId()), quantidade,
                            "Registro anterior à identificação do produto: a quantidade não pode ser retirada automaticamente; ajuste a consignação manualmente."));
                }
                continue;
            }
            if (r.valido() <= 0) continue;
            String nome = nomeDoProduto(consignacoes.get(registro.getConsignacaoId()), registro.getProdutoId(), registro.getProdutoVariacaoId());
            String chave = registro.getConsignacaoId() + "|" + registro.getProdutoId() + "|" + registro.getProdutoVariacaoId();
            agrupado.merge(chave, new MontagemDesvinculoDTOs.Retirado(registro.getConsignacaoId(), registro.getProdutoId(), nome, registro.getProdutoVariacaoId(), r.valido()),
                    (a, b) -> new MontagemDesvinculoDTOs.Retirado(a.consignacaoId(), a.produtoId(), a.produtoNome(), a.produtoVariacaoId(), a.quantidade() + b.quantidade()));
        }
        List<MontagemDesvinculoDTOs.Retirado> retirados = new ArrayList<>(agrupado.values());

        // consignações de onde sairiam produtos: não podem estar canceladas/confirmadas nem ter pré-acerto ativo
        Set<Long> ids = retirados.stream().map(MontagemDesvinculoDTOs.Retirado::consignacaoId).collect(Collectors.toCollection(java.util.TreeSet::new));
        for (Long id : ids) {
            Consignacao c = consignacoes.get(id);
            if (c == null) continue;
            if (Boolean.TRUE.equals(c.getCancelada())) bloqueios.add("A consignação " + id + " está cancelada e não pode ter produtos retirados.");
            else if (Boolean.TRUE.equals(c.getConfirmada())) bloqueios.add("A consignação " + id + " está confirmada e não pode ter produtos retirados.");
        }
        if (!ids.isEmpty()) {
            preAcertoRepository.findNaoCanceladosDasConsignacoes(ids).stream()
                    .map(p -> p.getConsignacao().getId()).distinct().sorted()
                    .forEach(id -> bloqueios.add("A consignação " + id + " possui pré-acerto e não pode ter produtos retirados."));
        }
        return new Plano(pedido, registrosDoPedido, retirados, naoRetirados, bloqueios);
    }

    private static String nomeDoProduto(Consignacao consignacao, UUID produtoId, Long variacaoId){
        if (consignacao == null) return null;
        return consignacao.getProdutos().stream()
                .filter(l -> l.getProduto() != null && l.getProduto().getId().equals(produtoId))
                .filter(l -> java.util.Objects.equals(l.getProdutoVariacao() != null ? l.getProdutoVariacao().getId() : null, variacaoId))
                .map(l -> l.getProduto().getNome()).findFirst().orElse(null);
    }

    private static String descricaoDoItem(Pedido pedido, Long pedidoProdutoId){
        return pedido.getProdutos().stream().filter(i -> i.getId().equals(pedidoProdutoId)).findFirst()
                .map(i -> i.getProduto() != null ? i.getProduto().getNome() : i.getDescricao()).orElse(null);
    }

    // prévia do desvínculo (sem nenhum efeito): o que seria retirado das consignações, o que não pode ser retirado automaticamente e os bloqueios
    @Transactional
    public MontagemDesvinculoDTOs.Previa previaDesvincularPedido(Long montagemId, Long pedidoId){
        Plano plano = planejarDesvinculo(this.findById(montagemId), pedidoId);
        int unidades = plano.retirados().stream().mapToInt(MontagemDesvinculoDTOs.Retirado::quantidade).sum();
        int produtos = (int) plano.retirados().stream().map(r -> r.produtoId() + "|" + r.produtoVariacaoId()).distinct().count();
        List<Long> consignacaoIds = plano.retirados().stream().map(MontagemDesvinculoDTOs.Retirado::consignacaoId).distinct().sorted().toList();
        return new MontagemDesvinculoDTOs.Previa(pedidoId, plano.bloqueios().isEmpty(), plano.bloqueios(), plano.retirados(), plano.naoRetirados(),
                unidades, produtos, consignacaoIds);
    }

    // desvincula o pedido e RETIRA das consignações os produtos que ele havia incluído (só o registrado; o adicionado à mão permanece). Tudo ou nada,
    // na mesma transação, com a montagem e as consignações bloqueadas
    @Transactional
    public MontagemDesvinculoResultado desvincularPedido(Long montagemId, Long pedidoId){
        MontagemMostruario montagem = this.findById(montagemId);
        validation.validarEditavel(montagem);
        bloquearMontagensDoCliente(montagem.getCliente().getId());
        montagem.getConsignacoes().stream().map(Consignacao::getId).sorted().forEach(consignacaoRepository::findByIdForUpdate);

        Plano plano = planejarDesvinculo(montagem, pedidoId);
        if (!plano.bloqueios().isEmpty()) throw new ItemInvalidoException(String.join(" ", plano.bloqueios()));

        Map<Long, List<ConsignacaoItemAdicionar>> porConsignacao = new java.util.TreeMap<>();
        for (var r : plano.retirados()) {
            porConsignacao.computeIfAbsent(r.consignacaoId(), k -> new ArrayList<>())
                    .add(new ConsignacaoItemAdicionar(r.produtoId(), r.produtoVariacaoId(), r.quantidade()));
        }
        porConsignacao.forEach(consignacaoService::retirarProdutos);
        itemIncluidoRepository.deleteAll(plano.registrosDoPedido());
        montagem.getPedidos().removeIf(p -> p.getId().equals(pedidoId));
        return new MontagemDesvinculoResultado(montagem, plano.retirados(), plano.naoRetirados());
    }

    public record MontagemDesvinculoResultado(MontagemMostruario montagem, List<MontagemDesvinculoDTOs.Retirado> retirados,
                                              List<MontagemDesvinculoDTOs.NaoRetirado> naoRetirados) {
    }

    // cria o pedido pelo PedidoService (mesmas regras de itens/preços) já para o cliente da montagem e o vincula,
    // tudo na mesma transação. O clienteId do body é substituído pelo da montagem; o mostruário vem só do body
    @Transactional
    public Pedido criarPedido(Long montagemId, PedidoRequestDTO request){
        MontagemMostruario montagem = this.findById(montagemId);
        validation.validarEditavel(montagem);

        request.setId(null);
        request.setClienteId(montagem.getCliente().getId());
        validar(request);

        Pedido pedido = pedidoService.create(request);
        montagem.getPedidos().add(pedido);
        return pedido;
    }

    @Transactional
    public Consignacao criarConsignacao(Long montagemId, ConsignacaoRequestDTO request){
        MontagemMostruario montagem = this.findById(montagemId);
        validation.validarEditavel(montagem);

        request.setId(null);
        request.setClienteId(montagem.getCliente().getId());
        validar(request);

        Consignacao consignacao = consignacaoService.create(request);
        montagem.getConsignacoes().add(consignacao);
        return consignacao;
    }

    // o body chega sem @Valid no controller: o clienteId/mostruarioId podem ser preenchidos aqui antes de validar
    private void validar(Object request){
        Set<ConstraintViolation<Object>> violacoes = validator.validate(request);
        if (!violacoes.isEmpty()) {
            throw new ItemInvalidoException(violacoes.stream()
                    .map(v -> v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; ")));
        }
    }

    // conferência sempre recalculada (pedidos/consignações podem mudar a qualquer momento)
    @Transactional
    public MontagemConferenciaDTO conferir(Long id){
        return conferencia.calcular(this.findById(id));
    }

    // SOMA, na consignação escolhida, os produtos dos pedidos já separados que ainda não foram incluídos: consignação com
    // 3 do produto + pedido com 4 = 7 (o que a consignação já tinha não abate o do pedido). O que foi incluído fica
    // registrado por item de pedido, para a conferência saber o que já entrou. O preço é o de venda do produto/variação,
    // como no cadastro da consignação
    @Transactional
    public MontagemConferenciaDTO adicionarPendentes(Long montagemId, Long consignacaoId){
        MontagemMostruario montagem = this.findById(montagemId);
        validation.validarEditavel(montagem);
        montagem.getConsignacoes().stream()
                .filter(c -> c.getId().equals(consignacaoId))
                .findFirst()
                .orElseThrow(() -> new ObjetoNaoEncontradoException("A consignação " + consignacaoId + " não está vinculada à montagem " + montagemId));

        // só entram produtos de pedidos já separados
        var pendentes = conferencia.itensPendentes(montagem).stream()
                .filter(p -> p.separado() && p.pendente() > 0)
                .toList();
        if (pendentes.isEmpty()) {
            throw new ItemInvalidoException("Não há produtos pendentes de pedidos separados para adicionar às consignações da montagem " + montagemId);
        }

        // uma linha por produto/variação, com a soma do pendente dos itens
        Map<String, ConsignacaoItemAdicionar> somados = new java.util.LinkedHashMap<>();
        for (var p : pendentes) {
            Long variacaoId = p.item().getProdutoVariacao() != null ? p.item().getProdutoVariacao().getId() : null;
            String chave = p.item().getProduto().getId() + ":" + (variacaoId != null ? variacaoId : "");
            somados.merge(chave,
                    new ConsignacaoItemAdicionar(p.item().getProduto().getId(), variacaoId, p.pendente()),
                    (a, b) -> new ConsignacaoItemAdicionar(a.produtoId(), a.produtoVariacaoId(), a.quantidade() + b.quantidade()));
        }
        consignacaoService.adicionarProdutos(consignacaoId, new ArrayList<>(somados.values()));

        // o índice único (montagem, item de pedido) permite um registro por item: se já existe (inválido por troca de
        // produto, limitado pelo conteúdo da consignação ou legado), ele é ATUALIZADO em vez de inserir outro
        LocalDateTime agora = LocalDateTime.now();
        Map<Long, MontagemItemIncluido> existentes = new java.util.HashMap<>();
        for (MontagemItemIncluido r : itemIncluidoRepository.findByMontagemId(montagemId)) {
            existentes.put(r.getPedidoProdutoId(), r);
        }
        for (var p : pendentes) {
            Long variacaoId = p.item().getProdutoVariacao() != null ? p.item().getProdutoVariacao().getId() : null;
            MontagemItemIncluido registro = existentes.get(p.item().getId());
            if (registro == null) {
                registro = new MontagemItemIncluido();
                registro.setMontagemId(montagemId);
                registro.setPedidoProdutoId(p.item().getId());
                registro.setQuantidade(p.pendente());
            } else {
                // o que continua valendo (p.incluido) mais o que entrou agora, nunca acima do disponível
                registro.setQuantidade(Math.min(p.incluido() + p.pendente(), p.disponivel()));
            }
            registro.setConsignacaoId(consignacaoId);
            registro.setProdutoId(p.item().getProduto().getId());
            registro.setProdutoVariacaoId(variacaoId);
            registro.setCreatedAt(agora);
            itemIncluidoRepository.save(registro);
        }
        return conferencia.calcular(montagem);
    }

    @Transactional
    public MontagemMostruario iniciar(Long id){
        MontagemMostruario montagem = this.findById(id);
        validation.validarIniciar(montagem);
        montagem.setStatus(StatusMontagem.EM_MONTAGEM);
        montagem.setIniciadaEm(LocalDateTime.now());
        montagem.setIniciadaPor(auditorAware.getCurrentAuditor().orElse(null));
        return montagem;
    }

    @Transactional
    public MontagemMostruario concluir(Long id){
        MontagemMostruario montagem = this.findById(id);
        validation.validarConcluir(montagem);
        validation.validarConferencia(conferencia.calcular(montagem));
        montagem.setStatus(StatusMontagem.CONCLUIDA);
        montagem.setConcluidaEm(LocalDateTime.now());
        // pedido sem cliente e/ou sem data de entrega recebe os da montagem (nenhum pedido pode ser enviado sem eles);
        // cancelados não são alterados
        for (Pedido pedido : montagem.getPedidos()) {
            if (pedido.getStatus() == StatusPedido.CANCELADO) continue;
            if (pedido.getCliente() == null) {
                pedido.setCliente(montagem.getCliente());
            }
            if (pedido.getDataEntrega() == null) {
                pedido.setDataEntrega(montagem.getDataEntrega());
            }
        }
        // os pedidos separados da montagem passam para Enviado (cancelados e já enviados ficam como estão);
        // na mesma transação: se alguma troca falhar, a montagem também não é concluída
        for (Pedido pedido : montagem.getPedidos()) {
            if (pedido.getStatus() == StatusPedido.SEPARADO) {
                PedidoStatusRequestDTO envio = new PedidoStatusRequestDTO();
                envio.setId(pedido.getId());
                envio.setStatus(StatusPedido.ENVIADO);
                pedidoService.updateStatus(envio);
            }
        }
        return montagem;
    }

    @Transactional
    public MontagemMostruario cancelar(Long id, String motivo){
        MontagemMostruario montagem = this.findById(id);
        validation.validarCancelar(montagem, motivo);
        montagem.setStatus(StatusMontagem.CANCELADA);
        montagem.setMotivoCancelamento(motivo.trim());
        return montagem;
    }
}
