package com.manager.app.acertoconsignacao;

import com.manager.app.acertoconsignacao.dto.AcertoConsignacaoProdutoRequestDTO;
import com.manager.app.acertoconsignacao.dto.AcertoConsignacaoRequestDTO;
import com.manager.app.acertoconsignacao.dto.AcertoConsignacaoResumoDTO;
import com.manager.app.acertoconsignacao.dto.ProdutoVendidoDTO;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.dto.ClienteResumoDTO;
import com.manager.app.consignacao.dto.QuantidadePorCategoriaDTO;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoRepository;
import com.manager.app.consignacao.ConsignacaoValidation;
import com.manager.app.joia.Joia;
import com.manager.app.joia.JoiaService;
import com.manager.app.preacerto.PreAcertoConsignacao;
import com.manager.app.preacerto.PreAcertoConsignacaoRepository;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.produto.ProdutoVariacao;
import com.manager.app.shared.TipoItem;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoEmUsoException;
import com.manager.app.shared.exception.ObjetoExistenteException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.ModoBusca;
import com.manager.app.shared.specification.SpecificationUtils;
import jakarta.persistence.criteria.JoinType;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AcertoConsignacaoService {

    private final AcertoConsignacaoRepository repository;
    private final ConsignacaoRepository consignacaoRepository;
    private final PreAcertoConsignacaoRepository preAcertoConsignacaoRepository;
    private final ProdutoService produtoService;
    private final JoiaService joiaService;
    private final ConsignacaoValidation consignacaoValidation;
    private final com.manager.app.configuracao.ConfiguracaoEmpresaProperties configuracaoEmpresa;
    private final com.manager.app.usuario.UsuarioResumoMapper usuarioResumoMapper;
    private final UsuarioAuditorAware usuarioAuditorAware;
    private final com.manager.app.financeiro.ContaReceberRepository contaReceberRepository;
    private final com.manager.app.financeiro.DocumentoFinanceiroService documentoFinanceiroService;
    private final com.manager.app.financeiro.ExcedenteAcertoService excedenteAcertoService;
    private final com.manager.app.financeiro.AjustePreAcertoService ajustePreAcertoService;

    public Page<AcertoConsignacao> findAll(String busca, ModoBusca modoBusca, Long consignacaoId, Boolean confirmado,
                                            LocalDate dataEntregaInicio, LocalDate dataEntregaFim,
                                            LocalDate dataPreAcertoInicio, LocalDate dataPreAcertoFim,
                                            LocalDate dataAcertoInicio, LocalDate dataAcertoFim,
                                            Pageable pageable){
        Specification<AcertoConsignacao> spec = comBusca(busca, modoBusca);

        if (consignacaoId != null) {
            Specification<AcertoConsignacao> consignacaoSpec = (root, query, cb) ->
                    cb.equal(root.get("consignacao").get("id"), consignacaoId);
            spec = SpecificationUtils.and(spec, consignacaoSpec);
        }

        if (confirmado != null) {
            Specification<AcertoConsignacao> confirmadoSpec = (root, query, cb) ->
                    cb.equal(root.get("confirmado"), confirmado);
            spec = SpecificationUtils.and(spec, confirmadoSpec);
        }

        // as datas vivem na Consignação referenciada, não no Acerto - precisa entrar pelo join
        if (dataEntregaInicio != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.apartirDe(cb, root.get("consignacao").get("dataEntrega"), dataEntregaInicio));
        }
        if (dataEntregaFim != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.ate(cb, root.get("consignacao").get("dataEntrega"), dataEntregaFim));
        }

        if (dataPreAcertoInicio != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.apartirDe(cb, root.get("consignacao").get("dataPreAcertoConsignacao"), dataPreAcertoInicio));
        }
        if (dataPreAcertoFim != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.ate(cb, root.get("consignacao").get("dataPreAcertoConsignacao"), dataPreAcertoFim));
        }

        if (dataAcertoInicio != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.apartirDe(cb, root.get("consignacao").get("dataAcertoConsignacao"), dataAcertoInicio));
        }
        if (dataAcertoFim != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.ate(cb, root.get("consignacao").get("dataAcertoConsignacao"), dataAcertoFim));
        }

        return repository.findAll(spec, pageable);
    }

    // versao enxuta pra listagem, no mesmo formato de ConsignacaoService.findAllResumo: sem os
    // produtos completos, só os agregados (já computados na entidade) que a listagem realmente usa
    public Page<AcertoConsignacaoResumoDTO> findAllResumo(String busca, ModoBusca modoBusca, Long consignacaoId, Boolean confirmado,
                                                           LocalDate dataEntregaInicio, LocalDate dataEntregaFim,
                                                           LocalDate dataPreAcertoInicio, LocalDate dataPreAcertoFim,
                                                           LocalDate dataAcertoInicio, LocalDate dataAcertoFim,
                                                           Pageable pageable){
        return findAll(busca, modoBusca, consignacaoId, confirmado,
                dataEntregaInicio, dataEntregaFim, dataPreAcertoInicio, dataPreAcertoFim, dataAcertoInicio, dataAcertoFim, pageable)
                .map(this::toResumoDTO);
    }

    private AcertoConsignacaoResumoDTO toResumoDTO(AcertoConsignacao acerto){
        Consignacao consignacao = acerto.getConsignacao();
        AcertoConsignacaoResumoDTO dto = new AcertoConsignacaoResumoDTO();
        dto.setId(acerto.getId());
        dto.setConsignacaoId(consignacao != null ? consignacao.getId() : null);
        dto.setPreAcertoId(acerto.getPreAcerto() != null ? acerto.getPreAcerto().getId() : null);
        dto.setCliente(consignacao != null ? ClienteResumoDTO.de(consignacao.getCliente()) : null);
        dto.setDesconto(acerto.getDesconto());
        dto.setObservacoes(acerto.getObservacoes());
        dto.setConfirmado(acerto.getConfirmado());
        dto.setQuantidadeProdutosAcertados(acerto.getQuantidadeProdutosAcertados());
        dto.setQuantidadeProdutosDevolvidos(acerto.getQuantidadeProdutosDevolvidos());
        dto.setValorTotalProdutosAcertados(acerto.getValorTotalProdutosAcertados());
        dto.setValorTotalComDesconto(acerto.getValorTotalComDesconto());
        dto.setQuantidadePorCategoria(quantidadePorCategoria(acerto));
        dto.setCreatedAt(acerto.getCreatedAt());
        dto.setUpdatedAt(acerto.getUpdatedAt());
        dto.setCreatedBy(usuarioResumoMapper.toResumoDTO(acerto.getCreatedBy()));
        dto.setUpdatedBy(usuarioResumoMapper.toResumoDTO(acerto.getUpdatedBy()));
        return dto;
    }

    // agrupa por categoria a quantidade efetivamente acertada (item da consignação menos o que foi
    // devolvido) - não dá pra somar direto do banco porque a quantidade acertada é uma diferença
    // entre duas tabelas (ConsignacaoProduto x AcertoConsignacaoProduto), então segue a mesma lógica
    // já usada em getQuantidadeProdutosAcertados/getValorTotalProdutosAcertados
    private List<QuantidadePorCategoriaDTO> quantidadePorCategoria(AcertoConsignacao acerto){
        Map<String, Integer> porCategoria = new LinkedHashMap<>();
        for (ConsignacaoProduto item : acerto.getConsignacao().getProdutos()) {
            AcertoConsignacaoProduto devolvido = acerto.devolvidoDe(item);
            int quantidadeDevolvida = devolvido != null ? devolvido.getQuantidade() : 0;
            int quantidadeAcertada = item.getQuantidade() - quantidadeDevolvida;
            if (quantidadeAcertada <= 0) continue;

            porCategoria.merge(categoriaDe(item), quantidadeAcertada, Integer::sum);
        }
        return porCategoria.entrySet().stream()
                .map(entry -> new QuantidadePorCategoriaDTO(entry.getKey(), entry.getValue()))
                .toList();
    }

    private String categoriaDe(ConsignacaoProduto item){
        if (item.getProduto() != null){
            return item.getProduto().getCategoria() != null ? item.getProduto().getCategoria().getNome() : "Sem categoria";
        }
        return item.getJoia().getCategoria() != null ? item.getJoia().getCategoria().getNome() : "Sem categoria";
    }

    private Specification<AcertoConsignacao> comBusca(String busca, ModoBusca modoBusca){
        if (busca == null || busca.isBlank()) return null;
        Long comoNumero = SpecificationUtils.comoLong(busca);
        return (root, query, cb) -> {
            var consignacao = root.join("consignacao", JoinType.LEFT);
            var cliente = consignacao.join("cliente", JoinType.LEFT);
            var mostruario = consignacao.join("mostruario", JoinType.LEFT);
            var preAcerto = root.join("preAcerto", JoinType.LEFT);
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>(List.of(
                    SpecificationUtils.likeIgnoreCase(cb, root.get("observacoes"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, cliente.get("codigo"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, cliente.get("nome"), busca, modoBusca),
                    // "número do mostruário" que o usuário vê na tela é a descrição
                    // (ex.: "5245"), não o id sequencial interno do banco
                    SpecificationUtils.likeIgnoreCase(cb, mostruario.get("descricao"), busca, modoBusca)
            ));
            if (comoNumero != null) {
                predicates.add(cb.equal(root.get("id"), comoNumero));
                predicates.add(cb.equal(consignacao.get("id"), comoNumero));
                predicates.add(cb.equal(preAcerto.get("id"), comoNumero));
            }
            return cb.or(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    public AcertoConsignacao findById(Long id){
        return repository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Acerto de consignação não encontrado. Id: " + id));
    }

    public List<ProdutoVendidoDTO> produtosVendidos(Long id){
        AcertoConsignacao acerto = this.findById(id);
        Consignacao consignacao = acerto.getConsignacao();

        List<ProdutoVendidoDTO> vendidos = new ArrayList<>();

        for (ConsignacaoProduto item : consignacao.getProdutos()) {
            AcertoConsignacaoProduto devolvido = acerto.devolvidoDe(item);
            int quantidadeDevolvida = devolvido != null ? devolvido.getQuantidade() : 0;
            int quantidadeVendida = item.getQuantidade() - quantidadeDevolvida;

            if (quantidadeVendida > 0) {
                BigDecimal valorTotal = item.getPreco().multiply(BigDecimal.valueOf(quantidadeVendida));
                vendidos.add(new ProdutoVendidoDTO(item.getProduto(), item.getProdutoVariacao(), item.getJoia(), quantidadeVendida, item.getPreco(), valorTotal, item.isExtra()));
            }
        }

        return vendidos;
    }

    private Consignacao resolverConsignacao(Long consignacaoId){
        if (consignacaoId == null) {
            throw new ItemInvalidoException("O campo Consignação é obrigatório.");
        }
        Consignacao consignacao = consignacaoRepository.findById(consignacaoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Consignação não encontrada. Id: " + consignacaoId));
        com.manager.app.consignacao.ConsignacaoValidation.exigirNaoCancelada(consignacao);
        return consignacao;
    }

    // referência opcional: se o usuário não informar preAcertoId, o Acerto simplesmente não fica
    // vinculado a nenhum Pré-acerto
    private PreAcertoConsignacao resolverPreAcerto(Long preAcertoId){
        if (preAcertoId == null) return null;
        return preAcertoConsignacaoRepository.findById(preAcertoId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Pré-acerto de consignação não encontrado. Id: " + preAcertoId));
    }

    private void validarConsignacaoDisponivel(Long consignacaoId){
        if (repository.existsByConsignacaoId(consignacaoId)) {
            throw new ObjetoExistenteException("A consignação já possui um acerto. Consignação: " + consignacaoId);
        }
    }

    private ProdutoVariacao resolverProdutoVariacao(Long produtoVariacaoId, UUID produtoId){
        if (produtoVariacaoId == null) return null;
        ProdutoVariacao variacao = produtoService.findVariacaoById(produtoVariacaoId);
        if (!variacao.getProduto().getId().equals(produtoId)) {
            throw new ItemInvalidoException("A combinação informada não pertence ao produto selecionado.");
        }
        return variacao;
    }

    // com a regra desligada (padrão da Charme) a API recusa qualquer item marcado como extra
    private void exigirExtrasSeHouver(AcertoConsignacaoRequestDTO request){
        if (request.getProdutos() != null && request.getProdutos().stream().anyMatch(AcertoConsignacaoProdutoRequestDTO::isExtra)) {
            ConsignacaoValidation.exigirExtrasHabilitados(configuracaoEmpresa);
        }
    }

    private ConsignacaoProduto buscarItemNaConsignacao(Consignacao consignacao, Produto produto, ProdutoVariacao produtoVariacao, Joia joia, boolean extra){
        for (ConsignacaoProduto item : consignacao.getProdutos()) {
            if (item.isExtra() != extra) continue;
            Long variacaoItemId = item.getProdutoVariacao() != null ? item.getProdutoVariacao().getId() : null;
            Long variacaoNovaId = produtoVariacao != null ? produtoVariacao.getId() : null;
            boolean mesmoProduto = produto != null && item.getProduto() != null
                    && item.getProduto().getId().equals(produto.getId())
                    && Objects.equals(variacaoItemId, variacaoNovaId);
            boolean mesmaJoia = joia != null && item.getJoia() != null && item.getJoia().getId().equals(joia.getId());
            if (mesmoProduto || mesmaJoia) {
                return item;
            }
        }
        throw new ItemInvalidoException("O produto informado não faz parte desta consignação.");
    }

    private void preencherItem(AcertoConsignacaoProduto item, AcertoConsignacaoProdutoRequestDTO produtoRequest, Consignacao consignacao){
        consignacaoValidation.validarItem(consignacao.getTipo(), produtoRequest.getProdutoId(), produtoRequest.getJoiaId(), produtoRequest.getProdutoVariacaoId());

        Produto produto = null;
        ProdutoVariacao produtoVariacao = null;
        Joia joia = null;

        if (consignacao.getTipo() == TipoItem.JOIA) {
            joia = joiaService.findByIdAndAtivo(produtoRequest.getJoiaId());
        } else {
            produto = produtoService.findByIdAndAtivo(produtoRequest.getProdutoId());
            produtoVariacao = resolverProdutoVariacao(produtoRequest.getProdutoVariacaoId(), produto.getId());
        }

        ConsignacaoProduto itemConsignacao = buscarItemNaConsignacao(consignacao, produto, produtoVariacao, joia, produtoRequest.isExtra());

        if (produtoRequest.getQuantidade() == null || produtoRequest.getQuantidade() <= 0) {
            throw new ItemInvalidoException("A quantidade devolvida deve ser maior que zero.");
        }
        if (produtoRequest.getQuantidade() > itemConsignacao.getQuantidade()) {
            throw new ItemInvalidoException("A quantidade devolvida não pode ser maior que a quantidade da consignação.");
        }

        item.setProduto(produto);
        item.setProdutoVariacao(produtoVariacao);
        item.setJoia(joia);
        item.setExtra(produtoRequest.isExtra());
        item.setQuantidade(produtoRequest.getQuantidade());
    }

    @Transactional
    public AcertoConsignacao create(AcertoConsignacaoRequestDTO request){
        Consignacao consignacao = resolverConsignacao(request.getConsignacaoId());

        if (!Boolean.TRUE.equals(consignacao.getConfirmada())) {
            throw new ItemInvalidoException("A consignação precisa estar confirmada para gerar um acerto. Consignação: " + consignacao.getId());
        }

        validarConsignacaoDisponivel(consignacao.getId());
        exigirExtrasSeHouver(request);

        AcertoConsignacao acerto = new AcertoConsignacao();
        acerto.setConsignacao(consignacao);
        acerto.setPreAcerto(resolverPreAcerto(request.getPreAcertoId()));
        acerto.setDesconto(request.getDesconto());
        acerto.setObservacoes(request.getObservacoes());

        for (AcertoConsignacaoProdutoRequestDTO produtoRequest : request.getProdutos()) {
            AcertoConsignacaoProduto item = new AcertoConsignacaoProduto();
            preencherItem(item, produtoRequest, consignacao);
            acerto.adicionarProduto(item);
        }

        return repository.save(acerto);
    }

    static final String MENSAGEM_COM_TITULO = "O acerto possui título a receber ativo e não pode ser alterado. Cancele o título para alterar.";

    // true quando o corpo pede mudança de desconto ou dos itens devolvidos (itens, quantidades)
    static boolean alteraValor(AcertoConsignacao atual, AcertoConsignacaoRequestDTO r) {
        java.math.BigDecimal descontoAtual = atual.getDesconto() == null ? java.math.BigDecimal.ZERO : atual.getDesconto();
        java.math.BigDecimal descontoNovo = r.getDesconto() == null ? java.math.BigDecimal.ZERO : r.getDesconto();
        if (descontoAtual.compareTo(descontoNovo) != 0) return true;
        List<AcertoConsignacaoProdutoRequestDTO> itens = r.getProdutos() == null ? List.of() : r.getProdutos();
        if (itens.size() != atual.getProdutos().size()) return true;
        for (AcertoConsignacaoProdutoRequestDTO item : itens) {
            AcertoConsignacaoProduto existente = null;
            for (AcertoConsignacaoProduto p : atual.getProdutos()) {
                if (p.isExtra() != item.isExtra()) continue;
                Long variacaoAtualId = p.getProdutoVariacao() != null ? p.getProdutoVariacao().getId() : null;
                boolean mesmoProduto = p.getProduto() != null && p.getProduto().getId().equals(item.getProdutoId())
                        && Objects.equals(variacaoAtualId, item.getProdutoVariacaoId());
                boolean mesmaJoia = p.getJoia() != null && p.getJoia().getId().equals(item.getJoiaId());
                if (mesmoProduto || mesmaJoia) {
                    existente = p;
                    break;
                }
            }
            if (existente == null || !Objects.equals(existente.getQuantidade(), item.getQuantidade())) return true;
        }
        return false;
    }

    @Transactional
    public AcertoConsignacao update(AcertoConsignacaoRequestDTO request){
        // bloqueio pessimista: serializa a edição com a geração de título a receber do mesmo acerto
        AcertoConsignacao acertoUpdate = request.getId() == null ? this.findById(null)
                : repository.findByIdForUpdate(request.getId())
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Acerto de consignação não encontrado. Id: " + request.getId()));

        if (Boolean.TRUE.equals(acertoUpdate.getConfirmado())) {
            throw new ObjetoEmUsoException("Não é possível editar um acerto confirmado. Id: " + acertoUpdate.getId());
        }
        // acerto não confirmado com título a receber ativo: mesma regra do pré-acerto (somente a observação pode mudar)
        if (contaReceberRepository.existsAcertoAtivo(acertoUpdate.getId()) && alteraValor(acertoUpdate, request)) {
            throw new ItemInvalidoException(MENSAGEM_COM_TITULO);
        }

        exigirExtrasSeHouver(request);
        Consignacao consignacao = acertoUpdate.getConsignacao();

        acertoUpdate.setPreAcerto(resolverPreAcerto(request.getPreAcertoId()));
        acertoUpdate.setDesconto(request.getDesconto());
        acertoUpdate.setObservacoes(request.getObservacoes());

        List<AcertoConsignacaoProduto> produtosAtuais = new ArrayList<>(acertoUpdate.getProdutos());

        for (AcertoConsignacaoProdutoRequestDTO produtoRequest : request.getProdutos()) {
            AcertoConsignacaoProduto produtoExistente = null;

            for (AcertoConsignacaoProduto produto : acertoUpdate.getProdutos()) {
                if (produto.isExtra() != produtoRequest.isExtra()) continue;
                Long variacaoAtualId = produto.getProdutoVariacao() != null ? produto.getProdutoVariacao().getId() : null;
                boolean mesmaVariacao = Objects.equals(variacaoAtualId, produtoRequest.getProdutoVariacaoId());
                boolean mesmoProduto = produto.getProduto() != null && produto.getProduto().getId().equals(produtoRequest.getProdutoId()) && mesmaVariacao;
                boolean mesmaJoia = produto.getJoia() != null && produto.getJoia().getId().equals(produtoRequest.getJoiaId());
                if (mesmoProduto || mesmaJoia) {
                    produtoExistente = produto;
                    break;
                }
            }

            if (produtoExistente != null) {
                preencherItem(produtoExistente, produtoRequest, consignacao);
                produtosAtuais.remove(produtoExistente);
            } else {
                AcertoConsignacaoProduto novoProduto = new AcertoConsignacaoProduto();
                preencherItem(novoProduto, produtoRequest, consignacao);
                acertoUpdate.adicionarProduto(novoProduto);
            }
        }

        for (AcertoConsignacaoProduto removerProduto : produtosAtuais) {
            acertoUpdate.removerProduto(removerProduto);
        }

        // Sem isso, uma edição que só mexe nos produtos (ex.: devolver um item) não
        // deixa o acerto marcado como "sujo" pro Hibernate, e updatedAt/updatedBy
        // nunca mudam - ver o comentário em AcertoConsignacaoRepository.tocarAtualizacao.
        LocalDateTime agora = LocalDateTime.now();
        var usuarioAtual = usuarioAuditorAware.getCurrentAuditor().orElse(null);
        repository.tocarAtualizacao(acertoUpdate.getId(), agora, usuarioAtual);
        acertoUpdate.setUpdatedAt(agora);
        acertoUpdate.setUpdatedBy(usuarioAtual);

        return acertoUpdate;
    }

    @Transactional
    public AcertoConsignacao confirmar(Long id){
        return confirmarComAviso(id, false).acerto();
    }

    public record ResultadoConfirmacao(AcertoConsignacao acerto, String aviso) {
    }

    @Transactional
    public ResultadoConfirmacao confirmarComAviso(Long id, boolean ajustarTituloPreAcerto){
        // mesma ordem de bloqueio da geração de título (consignação, depois acerto): serializa a confirmação com a geração e com outra confirmação
        List<Long> consignacaoIds = repository.consignacaoIdDe(id);
        if (consignacaoIds.isEmpty()) throw new ObjetoNaoEncontradoException("Acerto de consignação não encontrado. Id: " + id);
        consignacaoRepository.findByIdForUpdate(consignacaoIds.get(0));
        AcertoConsignacao acerto = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Acerto de consignação não encontrado. Id: " + id));

        if (Boolean.TRUE.equals(acerto.getConfirmado())) {
            throw new ItemInvalidoException("O acerto já está confirmado. Id: " + id);
        }

        // opção B: título do pré-acerto acima do acerto exige aceite explícito (ajustarTituloPreAcerto) e é reduzido para max(acerto, recebido)
        String aviso = ajustePreAcertoService.ajustarNaConfirmacao(acerto, ajustarTituloPreAcerto);
        acerto.setConfirmado(true);
        // acerto sem valor a pagar (0,00): registra o título zerado já quitado na mesma transação (sem pré-acerto titulado; idempotente)
        documentoFinanceiroService.gerarTituloZeradoDoAcerto(acerto);
        // excedente: o que o cliente efetivamente pagou dos títulos do pré-acerto acima do valor do acerto fica A_DESTINAR (regra isolada em ExcedenteAcertoCalculo)
        excedenteAcertoService.sincronizar(acerto.getConsignacao().getId());
        return new ResultadoConfirmacao(acerto, aviso);
    }
}
