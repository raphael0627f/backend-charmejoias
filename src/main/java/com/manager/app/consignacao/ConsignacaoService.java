package com.manager.app.consignacao;

import com.manager.app.consignacao.dto.ClienteResumoDTO;
import com.manager.app.consignacao.dto.ConsignacaoProdutoRequestDTO;
import com.manager.app.consignacao.dto.ConsignacaoRequestDTO;
import com.manager.app.consignacao.dto.ConsignacaoResumoDTO;
import com.manager.app.consignacao.dto.QuantidadePorCategoriaDTO;
import com.manager.app.acertojoia.AcertoJoiaConsignacao;
import com.manager.app.cliente.Cliente;
import com.manager.app.endereco.Endereco;
import com.manager.app.mostruario.MostruarioService;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoVariacao;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoEmUsoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.ModoBusca;
import com.manager.app.shared.TipoItem;
import com.manager.app.shared.specification.SpecificationUtils;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Subquery;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import com.manager.app.cliente.ClienteService;
import com.manager.app.produto.ProdutoService;
import com.manager.app.usuario.UsuarioResumoMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ConsignacaoService {

    private static final List<String> ORDEM_CATEGORIAS_PADRAO = List.of(
            "COSMÉTICOS", "ACESSÓRIOS", "LINGERIES", "FANTASIAS", "CALCINHAS", "CUECAS"
    );

    private static final List<String> ORDEM_CATEGORIAS_JOIA = List.of(
            "ANÉIS", "BRINCOS", "CORDÕES", "PINGENTES", "PULSEIRAS", "TORNOZELEIRAS", "ACESSÓRIOS"
    );

    private final ConsignacaoRepository repository;
    private final ConsignacaoProdutoRepository consignacaoProdutoRepository;
    private final com.manager.app.acertoconsignacao.AcertoConsignacaoRepository acertoConsignacaoRepository;
    private final ClienteService clienteService;
    private final ProdutoService produtoService;
    private final MostruarioService mostruarioService;
    private final ConsignacaoValidation validation;
    private final UsuarioResumoMapper usuarioResumoMapper;
    private final UsuarioAuditorAware usuarioAuditorAware;
    private final com.manager.app.preacerto.PreAcertoConsignacaoRepository preAcertoConsignacaoRepository;
    private final com.manager.app.montagem.MontagemMostruarioRepository montagemMostruarioRepository;
    private final com.manager.app.cidade.CidadeService cidadeService;
    private final com.manager.app.configuracao.ConfiguracaoEmpresaProperties configuracaoEmpresa;

    // logo dos relatórios de consignação, buscada numa pasta fora do projeto (mesmo nível da
    // pasta de XMLs de NFe) - se o arquivo não existir lá, o relatório sai sem logo em vez de
    // quebrar a geração
    @Value("${app.storage.relatorio-path}")
    private String relatorioPath;

    public Page<Consignacao> findAll(String busca, ModoBusca modoBusca, UUID clienteId, Boolean temCliente, Boolean temAcerto, Boolean confirmada, Boolean cancelada,
                                      LocalDate dataEntregaInicio, LocalDate dataEntregaFim,
                                      LocalDate dataPreAcertoInicio, LocalDate dataPreAcertoFim,
                                      LocalDate dataAcertoInicio, LocalDate dataAcertoFim,
                                      Pageable pageable){
        return findAll(busca, modoBusca, clienteId, temCliente, temAcerto, confirmada, cancelada, dataEntregaInicio, dataEntregaFim,
                dataPreAcertoInicio, dataPreAcertoFim, dataAcertoInicio, dataAcertoFim, null, null, pageable);
    }

    // cidadeId (id de /cidades): consignações cujo cliente tem essa cidade no endereço principal (404 se a cidade não existe)
    public Page<Consignacao> findAll(String busca, ModoBusca modoBusca, UUID clienteId, Boolean temCliente, Boolean temAcerto, Boolean confirmada, Boolean cancelada,
                                      LocalDate dataEntregaInicio, LocalDate dataEntregaFim,
                                      LocalDate dataPreAcertoInicio, LocalDate dataPreAcertoFim,
                                      LocalDate dataAcertoInicio, LocalDate dataAcertoFim, Long cidadeId, TipoItem tipo,
                                      Pageable pageable){
        Specification<Consignacao> spec = comBusca(busca, modoBusca);

        if (tipo != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> cb.equal(root.get("tipo"), tipo));
        }

        if (cidadeId != null) {
            spec = SpecificationUtils.and(spec, com.manager.app.cliente.ClienteCidadeSpecs.consignacaoDoClienteNaCidade(cidadeService.findById(cidadeId).getIbge()));
        }

        if (clienteId != null) {
            Specification<Consignacao> clienteIdSpec = (root, query, cb) -> cb.equal(root.get("cliente").get("id"), clienteId);
            spec = SpecificationUtils.and(spec, clienteIdSpec);
        }

        if (temCliente != null) {
            Specification<Consignacao> temClienteSpec = (root, query, cb) -> temCliente
                    ? cb.isNotNull(root.get("cliente"))
                    : cb.isNull(root.get("cliente"));
            spec = SpecificationUtils.and(spec, temClienteSpec);
        }

        if (temAcerto != null) {
            Specification<Consignacao> temAcertoSpec = (root, query, cb) -> {
                Subquery<Long> subquery = query.subquery(Long.class);
                var acertoConsignacaoRoot = subquery.from(AcertoJoiaConsignacao.class);
                subquery.select(acertoConsignacaoRoot.get("id"))
                        .where(cb.equal(acertoConsignacaoRoot.get("consignacao"), root));
                return temAcerto ? cb.exists(subquery) : cb.not(cb.exists(subquery));
            };
            spec = SpecificationUtils.and(spec, temAcertoSpec);
        }

        if (confirmada != null) {
            Specification<Consignacao> confirmadaSpec = (root, query, cb) -> cb.equal(root.get("confirmada"), confirmada);
            spec = SpecificationUtils.and(spec, confirmadaSpec);
        }

        // sem o filtro devolve todas, inclusive as canceladas (a tela e o "adicionar de outro documento" usam isso)
        if (cancelada != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> cb.equal(root.get("cancelada"), cancelada));
        }

        if (dataEntregaInicio != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.apartirDe(cb, root.get("dataEntrega"), dataEntregaInicio));
        }
        if (dataEntregaFim != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.ate(cb, root.get("dataEntrega"), dataEntregaFim));
        }

        if (dataPreAcertoInicio != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.apartirDe(cb, root.get("dataPreAcertoConsignacao"), dataPreAcertoInicio));
        }
        if (dataPreAcertoFim != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.ate(cb, root.get("dataPreAcertoConsignacao"), dataPreAcertoFim));
        }

        if (dataAcertoInicio != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.apartirDe(cb, root.get("dataAcertoConsignacao"), dataAcertoInicio));
        }
        if (dataAcertoFim != null) {
            spec = SpecificationUtils.and(spec, (root, query, cb) -> SpecificationUtils.ate(cb, root.get("dataAcertoConsignacao"), dataAcertoFim));
        }

        return repository.findAll(spec, pageable);
    }

    // versao enxuta pra listagem: nao toca em consignacao.produtos (evita carregar
    // produto/variacao/categoria/fornecedor/ncm inteiros por linha, que é o que deixava a
    // listagem lenta) - os agregados (itensCount, quantidadeTotal, valorTotal, quantidadePorCategoria)
    // vêm de duas queries de GROUP BY à parte, batendo só nos ids da página atual
    public Page<ConsignacaoResumoDTO> findAllResumo(String busca, ModoBusca modoBusca, UUID clienteId, Boolean temCliente, Boolean temAcerto, Boolean confirmada, Boolean cancelada,
                                                     LocalDate dataEntregaInicio, LocalDate dataEntregaFim,
                                                     LocalDate dataPreAcertoInicio, LocalDate dataPreAcertoFim,
                                                     LocalDate dataAcertoInicio, LocalDate dataAcertoFim,
                                                     Pageable pageable){
        return findAllResumo(busca, modoBusca, clienteId, temCliente, temAcerto, confirmada, cancelada, dataEntregaInicio, dataEntregaFim,
                dataPreAcertoInicio, dataPreAcertoFim, dataAcertoInicio, dataAcertoFim, null, null, pageable);
    }

    public Page<ConsignacaoResumoDTO> findAllResumo(String busca, ModoBusca modoBusca, UUID clienteId, Boolean temCliente, Boolean temAcerto, Boolean confirmada, Boolean cancelada,
                                                     LocalDate dataEntregaInicio, LocalDate dataEntregaFim,
                                                     LocalDate dataPreAcertoInicio, LocalDate dataPreAcertoFim,
                                                     LocalDate dataAcertoInicio, LocalDate dataAcertoFim, Long cidadeId, TipoItem tipo,
                                                     Pageable pageable){
        Page<Consignacao> pagina = findAll(busca, modoBusca, clienteId, temCliente, temAcerto, confirmada, cancelada,
                dataEntregaInicio, dataEntregaFim, dataPreAcertoInicio, dataPreAcertoFim, dataAcertoInicio, dataAcertoFim, cidadeId, tipo, pageable);

        List<Long> ids = pagina.getContent().stream().map(Consignacao::getId).toList();

        Map<Long, ConsignacaoTotaisProjecao> totaisPorId = new HashMap<>();
        Map<Long, List<QuantidadePorCategoriaDTO>> categoriasPorId = new HashMap<>();
        java.util.Set<Long> comAcertoConfirmado = new java.util.HashSet<>();

        if (!ids.isEmpty()) {
            for (ConsignacaoTotaisProjecao totais : consignacaoProdutoRepository.buscarTotais(ids)) {
                totaisPorId.put(totais.getConsignacaoId(), totais);
            }
            for (CategoriaQuantidadeProjecao linha : consignacaoProdutoRepository.buscarQuantidadePorCategoria(ids)) {
                categoriasPorId
                        .computeIfAbsent(linha.getConsignacaoId(), id -> new ArrayList<>())
                        .add(new QuantidadePorCategoriaDTO(linha.getCategoria(), linha.getQuantidade()));
            }
            comAcertoConfirmado.addAll(acertoConsignacaoRepository.findConsignacaoIdsComAcertoConfirmado(ids));
        }

        Map<Long, Long> montagens = montagensPorConsignacao(ids);
        return pagina.map(consignacao -> {
            ConsignacaoResumoDTO dto = toResumoDTO(consignacao, totaisPorId.get(consignacao.getId()),
                    categoriasPorId.get(consignacao.getId()), comAcertoConfirmado.contains(consignacao.getId()));
            dto.setMontagemId(montagens.get(consignacao.getId()));
            return dto;
        });
    }

    // consignacao -> numero da montagem, em lote (uma consulta). Ligada a mais de uma: vale a mais recente (maior id)
    // que nao esteja CANCELADA; sem montagem (ou so em canceladas) nao consta no mapa.
    public Map<Long, Long> montagensPorConsignacao(List<Long> consignacaoIds){
        Map<Long, Long> resultado = new HashMap<>();
        if (consignacaoIds.isEmpty()) return resultado;
        for (var vinculo : montagemMostruarioRepository.montagensDasConsignacoes(consignacaoIds)) {
            resultado.merge(vinculo.getConsignacaoId(), vinculo.getMontagemId(), Math::max);
        }
        return resultado;
    }

    private ConsignacaoResumoDTO toResumoDTO(Consignacao consignacao, ConsignacaoTotaisProjecao totais, List<QuantidadePorCategoriaDTO> quantidadePorCategoria, boolean acertoFinalizado){
        ConsignacaoResumoDTO dto = new ConsignacaoResumoDTO();
        dto.setId(consignacao.getId());
        dto.setDescricao(consignacao.getDescricao());
        dto.setTipo(consignacao.getTipo());
        dto.setCliente(consignacao.getCliente() != null
                ? new ClienteResumoDTO(consignacao.getCliente().getCodigo(), consignacao.getCliente().getNome())
                : null);
        dto.setMostruario(consignacao.getMostruario());
        dto.setDataEntrega(consignacao.getDataEntrega());
        dto.setDataPreAcertoConsignacao(consignacao.getDataPreAcertoConsignacao());
        dto.setDataAcertoConsignacao(consignacao.getDataAcertoConsignacao());
        dto.setConfirmada(consignacao.getConfirmada());
        dto.setCancelada(consignacao.getCancelada());
        dto.setMotivoCancelamento(consignacao.getMotivoCancelamento());
        dto.setCanceladaEm(consignacao.getCanceladaEm());
        dto.setCanceladaPor(usuarioResumoMapper.toResumoDTO(consignacao.getCanceladaPor()));
        dto.setAcertoFinalizado(acertoFinalizado);
        dto.setItensCount(totais != null ? totais.getItensCount().intValue() : 0);
        dto.setQuantidadeTotal(totais != null ? totais.getQuantidadeTotal() : 0);
        dto.setQuantidadeExtras(totais != null && totais.getQuantidadeExtras() != null ? totais.getQuantidadeExtras() : 0);
        dto.setValorTotal(totais != null ? totais.getValorTotal() : java.math.BigDecimal.ZERO);
        dto.setQuantidadePorCategoria(quantidadePorCategoria != null ? quantidadePorCategoria : List.of());
        dto.setCreatedAt(consignacao.getCreatedAt());
        dto.setUpdatedAt(consignacao.getUpdatedAt());
        dto.setCreatedBy(usuarioResumoMapper.toResumoDTO(consignacao.getCreatedBy()));
        dto.setUpdatedBy(usuarioResumoMapper.toResumoDTO(consignacao.getUpdatedBy()));
        return dto;
    }

    private Specification<Consignacao> comBusca(String busca, ModoBusca modoBusca){
        if (busca == null || busca.isBlank()) return null;
        Long comoNumero = SpecificationUtils.comoLong(busca);
        return (root, query, cb) -> {
            var cliente = root.join("cliente", JoinType.LEFT);
            var mostruario = root.join("mostruario", JoinType.LEFT);
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>(List.of(
                    SpecificationUtils.likeIgnoreCase(cb, root.get("descricao"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, cliente.get("codigo"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, cliente.get("nome"), busca, modoBusca),
                    // "número do mostruário" que o usuário vê na tela é a descrição
                    // (ex.: "5245"), não o id sequencial interno do banco
                    SpecificationUtils.likeIgnoreCase(cb, mostruario.get("descricao"), busca, modoBusca)
            ));
            if (comoNumero != null) {
                predicates.add(cb.equal(root.get("id"), comoNumero));
            }
            return cb.or(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    public Consignacao findById(Long id){
        return repository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Consignação não encontrada. Id: " + id));
    }

    private void preencherItem(ConsignacaoProduto produto, ConsignacaoProdutoRequestDTO produtoRequest, TipoItem tipo){
        validation.validarItem(tipo, produtoRequest.getProdutoId(), produtoRequest.getProdutoVariacaoId());

        var produtoEncontrado = produtoService.findByIdAndAtivo(produtoRequest.getProdutoId());
        validation.validarClasse(tipo, produtoEncontrado);
        produto.setProduto(produtoEncontrado);
        produto.setProdutoVariacao(resolverProdutoVariacao(produtoRequest.getProdutoVariacaoId(), produtoEncontrado.getId()));
    }

    private ProdutoVariacao resolverProdutoVariacao(Long produtoVariacaoId, UUID produtoId){
        if (produtoVariacaoId == null) return null;
        ProdutoVariacao variacao = produtoService.findVariacaoById(produtoVariacaoId);
        if (!variacao.getProduto().getId().equals(produtoId)) {
            throw new ItemInvalidoException("A combinação informada não pertence ao produto selecionado.");
        }
        return variacao;
    }

    // itens extras do request (lista opcional); só existem com app.regras.permitir-produtos-extras
    private List<ConsignacaoProdutoRequestDTO> extrasDe(ConsignacaoRequestDTO request){
        return request.getProdutosExtras() != null ? request.getProdutosExtras() : List.of();
    }

    private ConsignacaoProduto novoItem(ConsignacaoProdutoRequestDTO produtoRequest, TipoItem tipo, boolean extra){
        ConsignacaoProduto item = new ConsignacaoProduto();
        preencherItem(item, produtoRequest, tipo);
        item.setQuantidade(produtoRequest.getQuantidade());
        item.setPreco(produtoRequest.getPreco());
        item.setExtra(extra);
        return item;
    }

    // sincroniza os itens normais OU os extras: um produto pode existir como normal e como extra ao mesmo tempo, então o casamento respeita a marca
    private void sincronizarItens(Consignacao consignacao, List<ConsignacaoProdutoRequestDTO> itensRequest, TipoItem tipo, boolean extra, List<ConsignacaoProduto> produtosAtuais){
        for (ConsignacaoProdutoRequestDTO produtoRequest : itensRequest){
            ConsignacaoProduto produtoExistente = null;

            for (ConsignacaoProduto produto : consignacao.getProdutos()){
                if (produto.isExtra() != extra) continue;
                Long variacaoAtualId = produto.getProdutoVariacao() != null ? produto.getProdutoVariacao().getId() : null;
                boolean mesmaVariacao = Objects.equals(variacaoAtualId, produtoRequest.getProdutoVariacaoId());
                boolean mesmoProduto = produto.getProduto() != null && produto.getProduto().getId().equals(produtoRequest.getProdutoId()) && mesmaVariacao;
                if (mesmoProduto) {
                    produtoExistente = produto;
                    break;
                }
            }

            if(produtoExistente != null){

                if (!produtoExistente.getQuantidade().equals(produtoRequest.getQuantidade())) {
                    produtoExistente.setQuantidade(produtoRequest.getQuantidade());
                }

                if (produtoExistente.getPreco().compareTo(produtoRequest.getPreco()) != 0) {
                    produtoExistente.setPreco(produtoRequest.getPreco());
                }

                produtosAtuais.remove(produtoExistente);
            } else {
                consignacao.adicionarProduto(novoItem(produtoRequest, tipo, extra));
            }
        }
    }

    @Transactional
    public Consignacao create(ConsignacaoRequestDTO request){
        Consignacao consignacao = new Consignacao();

        if (!validation.clienteNovo(request.getClienteId())){
            consignacao.setCliente(clienteService.findByIdAndAtivo(request.getClienteId()));
        } else {
            consignacao.setCliente(null);
        }

        consignacao.setMostruario(mostruarioService.findById(request.getMostruarioId()));
        consignacao.setDescricao(request.getDescricao());
        consignacao.setTipo(request.getTipo());
        consignacao.setDataEntrega(request.getDataEntrega());
        consignacao.setDataPreAcertoConsignacao(request.getDataPreAcertoConsignacao());
        consignacao.setDataAcertoConsignacao(request.getDataAcertoConsignacao());

        if (!extrasDe(request).isEmpty()) ConsignacaoValidation.exigirExtrasHabilitados(configuracaoEmpresa);

        for (ConsignacaoProdutoRequestDTO produtoRequest : request.getProdutos()){
            consignacao.adicionarProduto(novoItem(produtoRequest, request.getTipo(), false));
        }
        for (ConsignacaoProdutoRequestDTO produtoRequest : extrasDe(request)){
            consignacao.adicionarProduto(novoItem(produtoRequest, request.getTipo(), true));
        }

        return repository.save(consignacao);
    }

    @Transactional
    public Consignacao update(ConsignacaoRequestDTO request){
        Consignacao consignacaoUpdate = this.findById(request.getId());

        if (Boolean.TRUE.equals(consignacaoUpdate.getCancelada())) {
            throw new ObjetoEmUsoException("Não é possível editar uma consignação cancelada.");
        }
        if (Boolean.TRUE.equals(consignacaoUpdate.getConfirmada())) {
            throw new ObjetoEmUsoException("Não é possível editar uma consignação confirmada. Id: " + consignacaoUpdate.getId());
        }

        if (!validation.clienteNovo(request.getClienteId())){
            consignacaoUpdate.setCliente(clienteService.findByIdAndAtivo(request.getClienteId()));
        } else {
            consignacaoUpdate.setCliente(null);
        }

        consignacaoUpdate.setMostruario(mostruarioService.findById(request.getMostruarioId()));
        consignacaoUpdate.setDescricao(request.getDescricao());
        consignacaoUpdate.setTipo(request.getTipo());
        consignacaoUpdate.setDataEntrega(request.getDataEntrega());
        consignacaoUpdate.setDataPreAcertoConsignacao(request.getDataPreAcertoConsignacao());
        consignacaoUpdate.setDataAcertoConsignacao(request.getDataAcertoConsignacao());

        List<ConsignacaoProduto> produtosAtuais = new ArrayList<>(consignacaoUpdate.getProdutos());

        if (!extrasDe(request).isEmpty()) ConsignacaoValidation.exigirExtrasHabilitados(configuracaoEmpresa);

        sincronizarItens(consignacaoUpdate, request.getProdutos(), request.getTipo(), false, produtosAtuais);
        sincronizarItens(consignacaoUpdate, extrasDe(request), request.getTipo(), true, produtosAtuais);

        for (ConsignacaoProduto removerProduto : produtosAtuais) {
            consignacaoUpdate.removerProduto(removerProduto);
        }

        // Sem isso, uma edição que só mexe nos produtos não deixa a consignação
        // marcada como "suja" pro Hibernate, e updatedAt/updatedBy nunca mudam - ver
        // o comentário em ConsignacaoRepository.tocarAtualizacao.
        LocalDateTime agora = LocalDateTime.now();
        var usuarioAtual = usuarioAuditorAware.getCurrentAuditor().orElse(null);
        repository.tocarAtualizacao(consignacaoUpdate.getId(), agora, usuarioAtual);
        consignacaoUpdate.setUpdatedAt(agora);
        consignacaoUpdate.setUpdatedBy(usuarioAtual);

        return consignacaoUpdate;
    }

    // soma produtos numa consignação existente (usado pela conferência da montagem): se o produto/variação já está
    // retira da consignação o que o pedido havia incluído (desvincular pedido da montagem): subtrai a quantidade da linha do produto/variação
    // (nunca abaixo de zero) e remove a linha que zerar. Só toca no que foi pedido: o restante da linha (adicionado à mão) permanece
    @Transactional
    public Consignacao retirarProdutos(Long id, List<ConsignacaoItemAdicionar> itens){
        Consignacao consignacao = this.findById(id);
        if (Boolean.TRUE.equals(consignacao.getCancelada())) {
            throw new ObjetoEmUsoException("Não é possível editar uma consignação cancelada.");
        }
        if (Boolean.TRUE.equals(consignacao.getConfirmada())) {
            throw new ObjetoEmUsoException("Não é possível editar uma consignação confirmada. Id: " + consignacao.getId());
        }
        for (ConsignacaoItemAdicionar retirar : itens) {
            int faltaRetirar = retirar.quantidade();
            for (ConsignacaoProduto linha : new ArrayList<>(consignacao.getProdutos())) {
                if (faltaRetirar <= 0) break;
                if (linha.isExtra() || linha.getProduto() == null || !linha.getProduto().getId().equals(retirar.produtoId())) continue;
                Long variacaoLinha = linha.getProdutoVariacao() != null ? linha.getProdutoVariacao().getId() : null;
                if (!Objects.equals(variacaoLinha, retirar.produtoVariacaoId())) continue;
                int atual = linha.getQuantidade() != null ? linha.getQuantidade() : 0;
                int retirada = Math.min(atual, faltaRetirar);
                faltaRetirar -= retirada;
                if (atual - retirada <= 0) consignacao.removerProduto(linha);
                else linha.setQuantidade(atual - retirada);
            }
        }
        LocalDateTime agora = LocalDateTime.now();
        var usuarioAtual = usuarioAuditorAware.getCurrentAuditor().orElse(null);
        repository.tocarAtualizacao(consignacao.getId(), agora, usuarioAtual);
        consignacao.setUpdatedAt(agora);
        consignacao.setUpdatedBy(usuarioAtual);
        return consignacao;
    }

    // na consignação a quantidade é somada, senão entra um item novo com o preço de venda do produto/variação
    @Transactional
    public Consignacao adicionarProdutos(Long id, List<ConsignacaoItemAdicionar> itens){
        Consignacao consignacao = this.findById(id);

        if (Boolean.TRUE.equals(consignacao.getCancelada())) {
            throw new ObjetoEmUsoException("Não é possível editar uma consignação cancelada.");
        }
        if (Boolean.TRUE.equals(consignacao.getConfirmada())) {
            throw new ObjetoEmUsoException("Não é possível editar uma consignação confirmada. Id: " + consignacao.getId());
        }
        if (consignacao.getTipo() != TipoItem.PRODUTO) {
            throw new ItemInvalidoException("Só é possível adicionar produtos em consignação do tipo PRODUTO. Id: " + consignacao.getId());
        }

        for (ConsignacaoItemAdicionar adicionar : itens) {
            var produto = produtoService.findByIdAndAtivo(adicionar.produtoId());
            ProdutoVariacao variacao = resolverProdutoVariacao(adicionar.produtoVariacaoId(), produto.getId());

            ConsignacaoProduto existente = consignacao.getProdutos().stream()
                    .filter(p -> !p.isExtra())
                    .filter(p -> p.getProduto() != null && p.getProduto().getId().equals(produto.getId()))
                    .filter(p -> Objects.equals(p.getProdutoVariacao() != null ? p.getProdutoVariacao().getId() : null, adicionar.produtoVariacaoId()))
                    .findFirst()
                    .orElse(null);

            if (existente != null) {
                existente.setQuantidade(existente.getQuantidade() + adicionar.quantidade());
            } else {
                BigDecimal preco = variacao != null && variacao.getPrecoVenda() != null ? variacao.getPrecoVenda() : produto.getPrecoVenda();
                if (preco == null || preco.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new ItemInvalidoException("O produto " + produto.getNome() + " não possui preço de venda cadastrado. Cadastre o preço antes de adicioná-lo à consignação.");
                }
                ConsignacaoProduto novo = new ConsignacaoProduto();
                novo.setProduto(produto);
                novo.setProdutoVariacao(variacao);
                novo.setQuantidade(adicionar.quantidade());
                novo.setPreco(preco);
                consignacao.adicionarProduto(novo);
            }
        }

        // mesmo motivo do update: sem isso updatedAt/updatedBy não mudam numa edição só de produtos
        LocalDateTime agora = LocalDateTime.now();
        var usuarioAtual = usuarioAuditorAware.getCurrentAuditor().orElse(null);
        repository.tocarAtualizacao(consignacao.getId(), agora, usuarioAtual);
        consignacao.setUpdatedAt(agora);
        consignacao.setUpdatedBy(usuarioAtual);
        return consignacao;
    }

    @Transactional
    public Consignacao confirmar(Long id){
        Consignacao consignacao = this.findById(id);

        if (Boolean.TRUE.equals(consignacao.getCancelada())) {
            throw new ItemInvalidoException("Não é possível confirmar uma consignação cancelada.");
        }
        if (Boolean.TRUE.equals(consignacao.getConfirmada())) {
            throw new ItemInvalidoException("A consignação já está confirmada. Id: " + id);
        }

        if (consignacao.getCliente() == null) {
            throw new ItemInvalidoException("Não é possível confirmar uma consignação sem cliente. Id: " + id);
        }

        consignacao.setConfirmada(true);
        return consignacao;
    }

    private static final int MOTIVO_CANCELAMENTO_TAMANHO_MINIMO = 5;

    // cancelamento definitivo da consignação inteira (sem reativar): só consignação não confirmada, sem pré-acerto/acerto
    // e fora de montagem em andamento; exige motivo (mínimo 5 caracteres, igual ao pedido) e registra quem/quando.
    // A consignação continua na lista, somente leitura.
    @Transactional
    public Consignacao cancelar(Long id, String motivo){
        if (motivo == null || motivo.isBlank()) {
            throw new ItemInvalidoException("O campo Motivo é obrigatório.");
        }
        if (motivo.trim().length() < MOTIVO_CANCELAMENTO_TAMANHO_MINIMO) {
            throw new ItemInvalidoException("O motivo do cancelamento deve ter ao menos " + MOTIVO_CANCELAMENTO_TAMANHO_MINIMO + " caracteres.");
        }
        com.manager.app.shared.TextoUtils.validarTexto(motivo, "O motivo do cancelamento", 1000);

        Consignacao consignacao = this.findById(id);
        if (Boolean.TRUE.equals(consignacao.getCancelada())) {
            throw new ItemInvalidoException("A consignação já está cancelada.");
        }
        if (Boolean.TRUE.equals(consignacao.getConfirmada())) {
            throw new ObjetoEmUsoException("Não é possível cancelar uma consignação confirmada.");
        }
        if (preAcertoConsignacaoRepository.existsByConsignacaoId(id) || acertoConsignacaoRepository.existsByConsignacaoId(id)) {
            throw new ObjetoEmUsoException("Não é possível cancelar a consignação, pois ela possui pré-acerto ou acerto.");
        }
        boolean emMontagemEmAndamento = montagemMostruarioRepository.findByConsignacoes_Id(id)
                .map(m -> m.getStatus() == com.manager.app.montagem.StatusMontagem.ABERTA
                        || m.getStatus() == com.manager.app.montagem.StatusMontagem.EM_MONTAGEM)
                .orElse(false);
        if (emMontagemEmAndamento) {
            throw new ObjetoEmUsoException("Não é possível cancelar a consignação, pois ela está vinculada a uma montagem em andamento. Desvincule-a da montagem antes de cancelar.");
        }

        consignacao.setCancelada(true);
        consignacao.setMotivoCancelamento(motivo.trim());
        consignacao.setCanceladaEm(LocalDateTime.now());
        consignacao.setCanceladaPor(usuarioAuditorAware.getCurrentAuditor().orElse(null));
        return consignacao;
    }

    private String categoriaDe(ConsignacaoProduto item){
        return item.getProduto().getCategoria() != null ? item.getProduto().getCategoria().getNome() : "";
    }

    private int indiceCategoria(String categoria, List<String> ordem){
        for (int i = 0; i < ordem.size(); i++){
            if (ordem.get(i).equalsIgnoreCase(categoria.trim())) return i;
        }
        return Integer.MAX_VALUE;
    }

    private long codigoNumerico(String codigo){
        if (codigo == null) return Long.MAX_VALUE;
        String digitos = codigo.replaceAll("\\D", "");
        if (digitos.isBlank()) return Long.MAX_VALUE;
        try {
            return Long.parseLong(digitos);
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }

    private List<ConsignacaoProduto> ordenarProdutos(Consignacao consignacao){
        List<ConsignacaoProduto> produtos = new ArrayList<>(consignacao.getProdutos());
        boolean joia = consignacao.getTipo() == TipoItem.JOIA;
        List<String> ordemCategorias = joia ? ORDEM_CATEGORIAS_JOIA : ORDEM_CATEGORIAS_PADRAO;

        Comparator<ConsignacaoProduto> porCategoria = Comparator
                .comparingInt((ConsignacaoProduto item) -> indiceCategoria(categoriaDe(item), ordemCategorias))
                .thenComparing(item -> categoriaDe(item).toLowerCase());

        Comparator<ConsignacaoProduto> porItem = Comparator.comparingLong(item -> codigoNumerico(item.getProdutoVariacao() != null ? item.getProdutoVariacao().getSku() : item.getProduto().getSku()));

        produtos.sort(Comparator.comparing(ConsignacaoProduto::isExtra).thenComparing(porCategoria).thenComparing(porItem));
        return produtos;
    }

    public List<Map<String, ?>> dataConsignacao(Consignacao consignacao){
        List<Map<String, ?>> linhas = new ArrayList<>();
        boolean mostraDataCriacao = configuracaoEmpresa.getRegras().isImpressoMostraDataCriacao();
        Cliente cliente = consignacao.getCliente();
        Endereco endereco = cliente != null ? cliente.getEnderecoPrincipal() : null;

        for (ConsignacaoProduto consignacaoProduto : ordenarProdutos(consignacao)){
            Map<String, Object> linha = new HashMap<>();
            Produto produto = consignacaoProduto.getProduto();
            ProdutoVariacao variacao = consignacaoProduto.getProdutoVariacao();
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");

            String codigo = variacao != null ? variacao.getSku() : produto.getSku();
            String nome = produto.getNome();
            String categoria = produto.getCategoria() != null ? produto.getCategoria().getNome() : null;

            linha.put("extra", consignacaoProduto.isExtra());
            linha.put("id", consignacao.getId() != null ? consignacao.getId().intValue() : null);
            // data de criação (ddMMyy) só quando a regra app.regras.impresso-mostra-data-criacao está ligada; o impresso a exibe somente com o parâmetro MOSTRA_DATA_CRIACAO
            linha.put("dataCriacao", mostraDataCriacao && consignacao.getCreatedAt() != null ? consignacao.getCreatedAt().format(DateTimeFormatter.ofPattern("ddMMyy")) : null);
            linha.put("dataEntrega", consignacao.getDataEntrega() != null ? consignacao.getDataEntrega().format(formatter) : null);
            linha.put("dataPreAcerto", consignacao.getDataPreAcertoConsignacao()!= null ? consignacao.getDataPreAcertoConsignacao().format(formatter) : null);
            linha.put("dataAcerto", consignacao.getDataAcertoConsignacao()!= null ? consignacao.getDataAcertoConsignacao().format(formatter) : null);
            linha.put("valorTotal", consignacao.getValorTotal() != null ? consignacao.getValorTotal().doubleValue() : null);
            linha.put("qtdProdutos", consignacao.getQuantidadeTotal());
            linha.put("kit", consignacao.getMostruario() != null ? consignacao.getMostruario().getDescricao() : "");
            linha.put("descricao", consignacao.getDescricao() != null ? consignacao.getDescricao() : "");

            linha.put("codProduto", codigo);
            // produto extra: sai no fim do impresso, num grupo próprio "Extras", com a marca "(Extra)" no nome (só existe com a regra permitir-produtos-extras)
            linha.put("nomeProduto", consignacaoProduto.isExtra() ? nome + " (Extra)" : nome);
            linha.put("valorProduto", consignacaoProduto.getPreco() != null ? consignacaoProduto.getPreco().doubleValue() : null);
            linha.put("qtdProduto", consignacaoProduto.getQuantidade());
            linha.put("tipoProduto", consignacaoProduto.isExtra() ? "Extras" : categoria);

            if (cliente != null){
                linha.put("codCliente", cliente.getCodigo());
                linha.put("nomeCliente", cliente.getNome());
                linha.put("cpf_cnpj", cliente.getCpf());
                linha.put("documento", cliente.getDocumento());
                linha.put("celular", cliente.getCelular());
                linha.put("telefone", cliente.getTelefone());
            }

            if (endereco != null){
                linha.put("cep", endereco.getCep());
                linha.put("logradouro", endereco.getLogradouro());
                linha.put("complemento", endereco.getComplemento() != null ? endereco.getComplemento() : "");
                linha.put("nuCasa", endereco.getNumero());
                linha.put("municipio", endereco.getMunicipio());
                linha.put("bairro", endereco.getBairro());
                linha.put("uf", endereco.getUf());
            }

            linhas.add(linha);
        }

        return linhas;
    }

    // imagens enviadas pela tela (banco); opcional: sem ele valem só os arquivos da pasta do servidor
    private com.manager.app.configuracao.ConfiguracaoImagemService imagensBanco;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setImagensBanco(com.manager.app.configuracao.ConfiguracaoImagemService imagensBanco) {
        this.imagensBanco = imagensBanco;
    }

    // cabeçalho/rodapé: banco (imagens.impresso.<TIPO>.<parte>) > arquivo da pasta do servidor
    private InputStream imagemDoImpresso(com.manager.app.configuracao.ConfiguracaoEmpresaProperties.ImpressoConsignacao impresso, String parte, String nomeArquivo) throws java.io.IOException {
        if (imagensBanco != null && impresso.getTipo() != null) {
            var doBanco = imagensBanco.doBancoPorChave("imagens.impresso." + impresso.getTipo().toUpperCase() + "." + parte);
            if (doBanco.isPresent()) return new java.io.ByteArrayInputStream(doBanco.get().conteudo());
        }
        return Files.newInputStream(arquivoDoImpresso(nomeArquivo));
    }

    private void exigirImagemDoImpresso(com.manager.app.configuracao.ConfiguracaoEmpresaProperties.ImpressoConsignacao impresso, String parte, String nomeArquivo) {
        if (imagensBanco != null && impresso.getTipo() != null
                && imagensBanco.doBancoPorChave("imagens.impresso." + impresso.getTipo().toUpperCase() + "." + parte).isPresent()) return;
        arquivoDoImpresso(nomeArquivo);
    }

    private Path arquivoDoImpresso(String nome) {
        Path arquivo = nome == null || nome.isBlank() ? null : Path.of(relatorioPath, nome);
        if (arquivo == null || !Files.isRegularFile(arquivo)) {
            throw new ItemInvalidoException("Imagem do impresso não encontrada na pasta de relatórios do servidor: " + (nome == null ? "(não configurada)" : nome) + ".");
        }
        return arquivo;
    }

    public byte[] gerarRelatorio(Long id, TipoRelatorioConsignacao tipo){
        var impresso = configuracaoEmpresa.impressoConsignacao(tipo.name());
        if (impresso == null) throw new ItemInvalidoException("Tipo de impresso da consignação não configurado.");
        // a falta de cabeçalho ou rodapé recusa só este impresso (400), antes de buscar a consignação, como sempre foi
        exigirImagemDoImpresso(impresso, "cabecalho", impresso.getCabecalho());
        exigirImagemDoImpresso(impresso, "rodape", impresso.getRodape());
        Consignacao consignacao = this.findById(id);
        return preencherImpresso(impresso, dataConsignacao(consignacao), consignacao.getCliente() == null);
    }

    // caminho único de geração do impresso (usado também pela prévia com dados fictícios)
    public byte[] preencherImpresso(com.manager.app.configuracao.ConfiguracaoEmpresaProperties.ImpressoConsignacao impresso, List<Map<String, ?>> linhas, boolean semCliente) {
        try {
            JRMapCollectionDataSource dataSource = new JRMapCollectionDataSource(linhas);
            Map<String, Object> params = new HashMap<>();
            params.put("MOSTRA_DATA_CRIACAO", configuracaoEmpresa.getRegras().isImpressoMostraDataCriacao());

            // cabeçalho (banco > pasta do servidor; a falta de um deles recusa só este impresso, com mensagem clara), rodapé e relatório de cada tipo
            params.put("cabecalho", imagemDoImpresso(impresso, "cabecalho", impresso.getCabecalho()));
            params.put("rodape", imagemDoImpresso(impresso, "rodape", impresso.getRodape()));
            String relPath = "/reports/consignacao/" + impresso.relatorioPara(semCliente);

            InputStream jasperStream = getClass().getResourceAsStream(relPath);
            if (jasperStream == null) throw new IllegalStateException("Relatório do impresso não encontrado: " + relPath);
            JasperPrint print = JasperFillManager.fillReport(jasperStream, params, dataSource);
            return JasperExportManager.exportReportToPdf(print);
        } catch (com.manager.app.shared.exception.ItemInvalidoException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Erro ao gerar relatório de consignação", e);
        }
    }

    /** Linhas FICTÍCIAS para a prévia do impresso (mesmas chaves do impresso real; nenhum dado de cliente ou venda reais). */
    public List<Map<String, ?>> linhasFicticias(boolean semCliente) {
        List<Map<String, ?>> linhas = new ArrayList<>();
        String[][] itens = {{"Anel", "EX-001", "Anel de exemplo"}, {"Anel", "EX-002", "Anel de exemplo 2"}, {"Brinco", "EX-003", "Brinco de exemplo"},
                {"Colar", "EX-004", "Colar de exemplo"}, {"Pulseira", "EX-005", "Pulseira de exemplo"}};
        for (int i = 0; i < itens.length; i++) {
            Map<String, Object> linha = new HashMap<>();
            linha.put("extra", false);
            linha.put("id", 12345);
            linha.put("dataCriacao", configuracaoEmpresa.getRegras().isImpressoMostraDataCriacao() ? "010126" : null);
            linha.put("dataEntrega", "01/01/2026");
            linha.put("dataPreAcerto", "15/01/2026");
            linha.put("dataAcerto", "31/01/2026");
            linha.put("valorTotal", 1000.0);
            linha.put("qtdProdutos", 10);
            linha.put("kit", "Mostruário de exemplo");
            linha.put("descricao", "Prévia com dados fictícios");
            linha.put("codProduto", itens[i][1]);
            linha.put("nomeProduto", itens[i][2]);
            linha.put("valorProduto", 100.0 + i * 10);
            linha.put("qtdProduto", 2);
            linha.put("tipoProduto", itens[i][0]);
            if (!semCliente) {
                linha.put("codCliente", "0000");
                linha.put("nomeCliente", "Cliente de Exemplo");
                linha.put("cpf_cnpj", "000.000.000-00");
                linha.put("documento", "000.000.000-00");
                linha.put("celular", "(00) 00000-0000");
                linha.put("telefone", "(00) 0000-0000");
                linha.put("cep", "00000-000");
                linha.put("logradouro", "Rua de Exemplo");
                linha.put("complemento", "");
                linha.put("nuCasa", "0");
                linha.put("municipio", "Cidade de Exemplo");
                linha.put("bairro", "Bairro de Exemplo");
                linha.put("uf", "UF");
            }
            linhas.add(linha);
        }
        return linhas;
    }
}
