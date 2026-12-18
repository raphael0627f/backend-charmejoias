package com.manager.app.produto;

import com.manager.app.produto.dto.PreviewVariacoesRequestDTO;
import com.manager.app.produto.dto.PreviewVariacoesResponseDTO;
import com.manager.app.produto.dto.ProdutoRelacoesDTO;
import com.manager.app.produto.dto.ProdutoVariacaoPreviewDTO;
import com.manager.app.produto.dto.ProdutoVariacaoRequestDTO;
import com.manager.app.produto.dto.VariacaoSelecionadaDTO;
import com.manager.app.grupo.Grupo;
import com.manager.app.grupo.TipoGrupo;
import com.manager.app.shared.NanoIdUtils;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoExistenteException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.grupo.GrupoValidation;
import com.manager.app.shared.specification.SpecificationUtils;
import com.manager.app.grupo.GrupoRepository;
import com.manager.app.shared.ModoBusca;
import com.manager.app.variacao.ItemVariacao;
import com.manager.app.variacao.ItemVariacaoRepository;
import com.manager.app.variacao.dto.ItemVariacaoDTO;
import jakarta.persistence.criteria.JoinType;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import com.manager.app.categoria.CategoriaService;
import com.manager.app.fornecedor.FornecedorService;
import com.manager.app.ncm.NcmService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProdutoService {

    private final ProdutoRepository repository;
    private final ProdutoVariacaoRepository produtoVariacaoRepository;
    private final ItemVariacaoRepository itemVariacaoRepository;
    private final GrupoRepository grupoRepository;
    private final FornecedorService fornecedorService;
    private final CategoriaService categoriaService;
    private final NcmService ncmService;
    private final ProdutoValidation validation;
    private final GrupoValidation grupoValidation;
    private final ProdutoImagemStorageService imagemStorageService;
    private final com.manager.app.configuracao.ConfiguracaoEmpresaProperties configuracao;

    private static final Pattern CODIGO_NUMERICO = Pattern.compile("^\\d{4}$");
    private static final int TAMANHO_CODIGO_BARRAS = 5;

    // classe ausente = PRODUTO (a empresa sem o módulo de joias nunca vê mudança)
    public static ClasseProduto classeOuPadrao(ClasseProduto classe){
        return classe == null ? ClasseProduto.PRODUTO : classe;
    }

    // com o módulo de joias desligado, a API recusa qualquer operação na classe JOIA (400)
    private void exigirClasseDisponivel(ClasseProduto classe){
        if (classe == ClasseProduto.JOIA && !configuracao.getModulos().isJoias()) {
            throw new ItemInvalidoException("O cadastro de joias não está habilitado para esta empresa.");
        }
    }

    // gravação exige a permissão da classe: PRODUTO_GERENCIAR para produto, JOIA_GERENCIAR para joia.
    // O controller já exige uma das duas; sem usuário autenticado (chamada interna) não há o que checar.
    private void exigirPermissaoDaClasse(ClasseProduto classe){
        var autenticacao = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (autenticacao == null) return;
        String necessaria = classe == ClasseProduto.JOIA ? "JOIA_GERENCIAR" : "PRODUTO_GERENCIAR";
        if (autenticacao.getAuthorities().stream().noneMatch(a -> necessaria.equals(a.getAuthority()))) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Você não tem permissão para gerenciar " + (classe == ClasseProduto.JOIA ? "joias." : "produtos."));
        }
    }

    public Page<Produto> findAll(String busca, ModoBusca modoBusca, Boolean ativo, Long categoriaId, Long fornecedorId, List<Long> gruposIds, ClasseProduto classeInformada, Pageable pageable){
        ClasseProduto classe = classeOuPadrao(classeInformada);
        exigirClasseDisponivel(classe);
        Specification<Produto> spec = comBusca(busca, modoBusca);
        Specification<Produto> classeSpec = (root, query, cb) -> cb.equal(root.get("classe"), classe);
        spec = spec == null ? classeSpec : spec.and(classeSpec);

        if (ativo != null) {
            Specification<Produto> ativoSpec = (root, query, cb) -> cb.equal(root.get("ativo"), ativo);
            spec = spec == null ? ativoSpec : spec.and(ativoSpec);
        }

        if (categoriaId != null) {
            Specification<Produto> categoriaSpec = (root, query, cb) -> cb.equal(root.get("categoria").get("id"), categoriaId);
            spec = spec == null ? categoriaSpec : spec.and(categoriaSpec);
        }

        if (fornecedorId != null) {
            Specification<Produto> fornecedorSpec = (root, query, cb) -> cb.equal(root.get("fornecedor").get("id"), fornecedorId);
            spec = spec == null ? fornecedorSpec : spec.and(fornecedorSpec);
        }

        if (gruposIds != null && !gruposIds.isEmpty()) {
            Specification<Produto> grupoSpec = (root, query, cb) -> {
                query.distinct(true);
                return root.join("grupos").get("id").in(gruposIds);
            };
            spec = spec == null ? grupoSpec : spec.and(grupoSpec);
        }

        return repository.findAll(spec, pageable);
    }

    // também busca pelo sku/código de barras das variações (não só do produto
    // pai) - sem isso, digitar o sku completo de uma variação (ex.: o "-AU23"
    // no final) não achava o produto, já que esses campos só existem na
    // variação. `distinct` evita repetir o mesmo produto quando mais de uma
    // variação bate com o termo.
    private Specification<Produto> comBusca(String busca, ModoBusca modoBusca){
        if (busca == null || busca.isBlank()) return null;
        return (root, query, cb) -> {
            query.distinct(true);
            var variacao = root.join("variacoes", JoinType.LEFT);
            return cb.or(
                    SpecificationUtils.likeIgnoreCase(cb, root.get("nome"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, root.get("sku"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, root.get("referencia"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, variacao.get("sku"), busca, modoBusca),
                    SpecificationUtils.likeIgnoreCase(cb, variacao.get("codigoBarras"), busca, modoBusca)
            );
        };
    }

    public Produto findById(UUID id){
        return repository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Produto não encontrado. Id: " + id));
    }

    public Produto findByIdAndAtivo(UUID id){
        return repository.findByIdAndAtivoTrue(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Produto não encontrado ou inativo. Id: " + id));
    }

    public Produto findBySku(String sku){
        return repository.findBySkuAndClasseAndAtivoTrue(sku, ClasseProduto.PRODUTO).orElseThrow(() -> new ObjetoNaoEncontradoException("Produto não encontrado. SKU: " + sku));
    }

    // busca exata pra bipagem de código de barras (Consignações, Pré-acertos, Nota Fiscal, Pedidos,
    // Etiquetas): tenta por sku/codigoBarras primeiro (produto ou variação), só cai pra referência se
    // não achar nada - mesmo comportamento que já existia replicado nos formulários do frontend
    public List<Produto> buscarExata(String termo, ClasseProduto classeInformada){
        ClasseProduto classe = classeOuPadrao(classeInformada);
        exigirClasseDisponivel(classe);
        List<Produto> porSkuOuCodigoBarras = repository.buscarExataPorSkuOuCodigoBarras(termo, classe);
        if (!porSkuOuCodigoBarras.isEmpty()) {
            return porSkuOuCodigoBarras;
        }
        return repository.buscarExataPorReferencia(termo, classe);
    }

    public ProdutoVariacao findVariacaoById(Long id){
        return produtoVariacaoRepository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Variação de produto não encontrada. Id: " + id));
    }

    public String proximoSku(){
        return proximoSku(null, null);
    }

    // quando uma letra é informada, o SKU sugerido passa a ser "<número><LETRA>"
    // (ex.: "0001G") — o número é o próximo ainda não usado por nenhum SKU
    // (de produto ou de variação) terminado nessa mesma letra, diferente do
    // fluxo sem letra, que só olha o prefixo numérico de 4 dígitos.
    public String proximoSku(String letra, ClasseProduto classeInformada){
        ClasseProduto classe = classeOuPadrao(classeInformada);
        exigirClasseDisponivel(classe);
        String letraNormalizada = letra == null ? "" : letra.trim().toUpperCase();
        if (letraNormalizada.isEmpty()) {
            Set<Integer> usados = new HashSet<>();
            for (String sku : repository.findAllSkusByClasse(classe)) {
                if (sku == null || sku.length() < 4) continue;
                String prefixo = sku.substring(0, 4);
                if (CODIGO_NUMERICO.matcher(prefixo).matches()) {
                    usados.add(Integer.parseInt(prefixo));
                }
            }

            int proximo = 1;
            while (usados.contains(proximo)) {
                proximo++;
            }
            return String.format("%04d", proximo);
        }

        Set<String> skusExistentes = new HashSet<>();
        for (String sku : repository.findAllSkusByClasse(classe)) {
            if (sku != null) skusExistentes.add(sku.trim().toUpperCase());
        }
        for (String sku : produtoVariacaoRepository.findAllSkusByClasse(classe)) {
            if (sku != null) skusExistentes.add(sku.trim().toUpperCase());
        }

        int proximo = 1;
        String candidato;
        do {
            candidato = String.format("%04d", proximo) + letraNormalizada;
            proximo++;
        } while (skusExistentes.contains(candidato));
        return candidato;
    }

    public PreviewVariacoesResponseDTO previewCombinacoes(PreviewVariacoesRequestDTO dto){
        Set<Long> variacaoIdsVistos = new HashSet<>();
        List<List<ItemVariacao>> grupos = new ArrayList<>();

        for (VariacaoSelecionadaDTO selecao : dto.getVariacoesSelecionadas()) {
            if (!variacaoIdsVistos.add(selecao.getVariacaoId())) {
                throw new ItemInvalidoException("A variação foi selecionada mais de uma vez: " + selecao.getVariacaoId());
            }

            Map<Long, ItemVariacao> itensPorId = itemVariacaoRepository.findAllById(selecao.getItensVariacaoIds()).stream()
                    .collect(Collectors.toMap(ItemVariacao::getId, i -> i));

            List<ItemVariacao> itensOrdenados = new ArrayList<>();
            for (Long itemId : selecao.getItensVariacaoIds()) {
                ItemVariacao item = itensPorId.get(itemId);
                if (item == null) {
                    throw new ObjetoNaoEncontradoException("Item de variação não encontrado. Id: " + itemId);
                }
                if (!item.getVariacao().getId().equals(selecao.getVariacaoId())) {
                    throw new ItemInvalidoException("O item " + itemId + " não pertence à variação " + selecao.getVariacaoId());
                }
                itensOrdenados.add(item);
            }
            grupos.add(itensOrdenados);
        }

        List<List<ItemVariacao>> combinacoes = cartesianProduct(grupos);

        List<ProdutoVariacaoPreviewDTO> resultado = combinacoes.stream()
                .map(combo -> new ProdutoVariacaoPreviewDTO(montarSku(dto.getSkuPai(), combo), toItemVariacaoDTOs(combo)))
                .toList();

        return new PreviewVariacoesResponseDTO(resultado);
    }

    private List<List<ItemVariacao>> cartesianProduct(List<List<ItemVariacao>> grupos){
        List<List<ItemVariacao>> resultado = new ArrayList<>();
        resultado.add(new ArrayList<>());
        for (List<ItemVariacao> grupo : grupos) {
            List<List<ItemVariacao>> novo = new ArrayList<>();
            for (List<ItemVariacao> combinacaoParcial : resultado) {
                for (ItemVariacao item : grupo) {
                    List<ItemVariacao> combinacao = new ArrayList<>(combinacaoParcial);
                    combinacao.add(item);
                    novo.add(combinacao);
                }
            }
            resultado = novo;
        }
        return resultado;
    }

    private String montarSku(String skuPai, List<ItemVariacao> itens){
        return skuPai + "-" + itens.stream().map(ItemVariacao::getValor).collect(Collectors.joining(""));
    }

    private List<ItemVariacaoDTO> toItemVariacaoDTOs(List<ItemVariacao> itens){
        return itens.stream().map(item -> {
            ItemVariacaoDTO itemDTO = new ItemVariacaoDTO();
            itemDTO.setId(item.getId());
            itemDTO.setNome(item.getNome());
            itemDTO.setValor(item.getValor());
            itemDTO.setAtivo(item.isAtivo());
            return itemDTO;
        }).toList();
    }

    private List<ItemVariacao> resolverItensOrdenados(List<Long> itensVariacaoIds){
        Map<Long, ItemVariacao> itensPorId = itemVariacaoRepository.findAllById(itensVariacaoIds).stream()
                .collect(Collectors.toMap(ItemVariacao::getId, i -> i));

        List<ItemVariacao> itensOrdenados = new ArrayList<>();
        Set<Long> variacoesUsadas = new HashSet<>();
        for (Long itemId : itensVariacaoIds) {
            ItemVariacao item = itensPorId.get(itemId);
            if (item == null) {
                throw new ObjetoNaoEncontradoException("Item de variação não encontrado. Id: " + itemId);
            }
            if (!variacoesUsadas.add(item.getVariacao().getId())) {
                throw new ItemInvalidoException("A combinação contém mais de um item da mesma variação: " + item.getVariacao().getNome());
            }
            itensOrdenados.add(item);
        }
        return itensOrdenados;
    }

    private void validarSkuVariacaoUnico(String sku, ClasseProduto classe, Long idAtual){
        validarSkuVariacaoUnico(sku, classe, idAtual, null);
    }

    // `produtoIgnorado` exclui as variações do próprio produto sendo salvo: ao
    // regenerar combinações após excluir alguma, a nova variação (id ainda nulo)
    // pode reaproveitar o SKU de uma variação antiga do mesmo produto que só será
    // removida depois, no fim do update — sem isso o SKU aparece como "já existente"
    // mesmo pertencendo ao próprio produto que está sendo editado.
    private void validarSkuVariacaoUnico(String sku, ClasseProduto classe, Long idAtual, java.util.UUID produtoIgnorado){
        boolean existeEmProduto = repository.existsBySkuAndClasse(sku, classe);
        boolean existeEmVariacao;
        if (idAtual != null) {
            existeEmVariacao = produtoVariacaoRepository.existsBySkuAndClasseAndIdNot(sku, classe, idAtual);
        } else if (produtoIgnorado != null) {
            existeEmVariacao = produtoVariacaoRepository.existsBySkuAndClasseAndProdutoIdNot(sku, classe, produtoIgnorado);
        } else {
            existeEmVariacao = produtoVariacaoRepository.existsBySkuAndClasse(sku, classe);
        }
        if (existeEmProduto || existeEmVariacao) {
            throw new ObjetoExistenteException("Já existe um produto cadastrado com este SKU: " + sku);
        }
    }

    public boolean skuDisponivel(String sku, ClasseProduto classeInformada, UUID ignorarProdutoId, Long ignorarProdutoVariacaoId){
        ClasseProduto classe = classeOuPadrao(classeInformada);
        exigirClasseDisponivel(classe);
        boolean existeEmProduto = ignorarProdutoId != null
                ? repository.existsBySkuAndClasseAndIdNot(sku, classe, ignorarProdutoId)
                : repository.existsBySkuAndClasse(sku, classe);
        boolean existeEmVariacao = ignorarProdutoVariacaoId != null
                ? produtoVariacaoRepository.existsBySkuAndClasseAndIdNot(sku, classe, ignorarProdutoVariacaoId)
                : produtoVariacaoRepository.existsBySkuAndClasse(sku, classe);
        return !existeEmProduto && !existeEmVariacao;
    }

    // codigo de barras compartilha o mesmo "espaco" entre produto simples e variacao -
    // um nao pode gerar um codigo que ja exista no outro
    private String gerarCodigoBarrasUnico(ClasseProduto classe){
        String codigo;
        do {
            codigo = NanoIdUtils.generate(TAMANHO_CODIGO_BARRAS);
        } while (repository.existsByCodigoBarrasAndClasse(codigo, classe) || produtoVariacaoRepository.existsByCodigoBarrasAndClasse(codigo, classe));
        return codigo;
    }

    private void validarCombinacoesDuplicadas(List<ProdutoVariacaoRequestDTO> variacoesRequest){
        Set<Set<Long>> combinacoesVistas = new HashSet<>();
        for (ProdutoVariacaoRequestDTO reqVar : variacoesRequest) {
            Set<Long> chave = new LinkedHashSet<>(reqVar.getItensVariacaoIds());
            if (!combinacoesVistas.add(chave)) {
                throw new ItemInvalidoException("Existem combinações de variação duplicadas na solicitação.");
            }
        }
    }

    private ProdutoVariacao montarNovaVariacao(ProdutoVariacaoRequestDTO reqVar, ClasseProduto classe){
        return montarNovaVariacao(reqVar, classe, null);
    }

    private ProdutoVariacao montarNovaVariacao(ProdutoVariacaoRequestDTO reqVar, ClasseProduto classe, java.util.UUID produtoIgnorado){
        List<ItemVariacao> itensOrdenados = resolverItensOrdenados(reqVar.getItensVariacaoIds());
        validarSkuVariacaoUnico(reqVar.getSku(), classe, null, produtoIgnorado);

        ProdutoVariacao pv = new ProdutoVariacao();
        pv.setSku(reqVar.getSku());
        pv.setPrecoCusto(reqVar.getPrecoCusto());
        pv.setPrecoVenda(reqVar.getPrecoVenda());
        pv.setQuantidadeEstoque(reqVar.getQuantidadeEstoque());
        pv.setAtivo(reqVar.isAtivo());
        pv.setClasse(classe);
        pv.setCodigoBarras(gerarCodigoBarrasUnico(classe));
        itensOrdenados.forEach(item -> {
            ProdutoVariacaoItem pvi = new ProdutoVariacaoItem();
            pvi.setItemVariacao(item);
            pv.adicionarItem(pvi);
        });
        return pv;
    }

    @Transactional
    public Produto create(Produto produto, ProdutoRelacoesDTO relacoes, List<ProdutoVariacaoRequestDTO> variacoesRequest){
        ClasseProduto classe = classeOuPadrao(produto.getClasse());
        exigirClasseDisponivel(classe);
        exigirPermissaoDaClasse(classe);
        produto.setClasse(classe);
        validation.skuExistenteCreate(produto.getSku(), classe);

        produto.setCategoria(categoriaService.findById(relacoes.getCategoriaId()));
        produto.setFornecedor(relacoes.getFornecedorId() != null
                ? fornecedorService.findById(relacoes.getFornecedorId())
                : null);
        produto.setNcm(relacoes.getNcmCodigo() != null
                ? ncmService.findById(relacoes.getNcmCodigo())
                : null);

        produto.setGrupos(resolverGrupos(relacoes.getGruposIds()));

        if (produto.getQuantidadeEstoque() == null) {
            produto.setQuantidadeEstoque(0);
        }

        if (produto.getTipo() == TipoProduto.SIMPLES) {
            if (variacoesRequest != null && !variacoesRequest.isEmpty()) {
                throw new ItemInvalidoException("Produto simples não pode ter variações.");
            }
            if (produto.getPrecoVenda() == null) {
                throw new ItemInvalidoException("O preço de venda é obrigatório para produto simples.");
            }
            produto.setCodigoBarras(gerarCodigoBarrasUnico(classe));
        } else {
            if (variacoesRequest == null || variacoesRequest.isEmpty()) {
                throw new ItemInvalidoException("Produto variável deve ter ao menos uma combinação de variação.");
            }
            validarCombinacoesDuplicadas(variacoesRequest);
            for (ProdutoVariacaoRequestDTO reqVar : variacoesRequest) {
                produto.adicionarVariacao(montarNovaVariacao(reqVar, classe));
            }
        }

        return repository.save(produto);
    }

    @Transactional
    public Produto update(Produto produto, ProdutoRelacoesDTO relacoes, List<ProdutoVariacaoRequestDTO> variacoesRequest){
        Produto produtoUpdate = repository.findById(produto.getId()).orElseThrow(() -> new ObjetoNaoEncontradoException("Produto não encontrado. Id: " + produto.getId()));
        ClasseProduto classe = produtoUpdate.getClasse();
        if (produto.getClasse() != null && produto.getClasse() != classe) {
            throw new ItemInvalidoException("Não é permitido alterar a classe de um produto já cadastrado.");
        }
        exigirClasseDisponivel(classe);
        exigirPermissaoDaClasse(classe);
        validation.skuExistenteUpdate(produto.getSku(), produto.getId(), classe);

        produtoUpdate.setSku(produto.getSku());
        produtoUpdate.setReferencia(produto.getReferencia());
        produtoUpdate.setNome(produto.getNome());
        produtoUpdate.setTipo(produto.getTipo());
        produtoUpdate.setPrecoCusto(produto.getPrecoCusto());
        produtoUpdate.setPrecoVenda(produto.getPrecoVenda());
        produtoUpdate.setQuantidadeEstoque(produto.getQuantidadeEstoque() != null ? produto.getQuantidadeEstoque() : 0);
        produtoUpdate.setAtivo(produto.isAtivo());
        produtoUpdate.setObservacoes(produto.getObservacoes());
        produtoUpdate.setOrigemProduto(produto.getOrigemProduto());
        produtoUpdate.setUnidadeComercial(produto.getUnidadeComercial());
        produtoUpdate.setCodigoSituacaoTributariaIcms(produto.getCodigoSituacaoTributariaIcms());
        produtoUpdate.setCodigoSituacaoTributariaPis(produto.getCodigoSituacaoTributariaPis());
        produtoUpdate.setCodigoSituacaoTributariaCofins(produto.getCodigoSituacaoTributariaCofins());
        produtoUpdate.setCategoria(categoriaService.findById(relacoes.getCategoriaId()));
        produtoUpdate.setFornecedor(relacoes.getFornecedorId() != null
                ? fornecedorService.findById(relacoes.getFornecedorId())
                : null);
        produtoUpdate.setNcm(relacoes.getNcmCodigo() != null
                ? ncmService.findById(relacoes.getNcmCodigo())
                : null);

        produtoUpdate.setGrupos(resolverGrupos(relacoes.getGruposIds()));

        if (produtoUpdate.getTipo() == TipoProduto.SIMPLES) {
            if (variacoesRequest != null && !variacoesRequest.isEmpty()) {
                throw new ItemInvalidoException("Produto simples não pode ter variações.");
            }
            if (produtoUpdate.getPrecoVenda() == null) {
                throw new ItemInvalidoException("O preço de venda é obrigatório para produto simples.");
            }
            if (produtoUpdate.getCodigoBarras() == null) {
                produtoUpdate.setCodigoBarras(gerarCodigoBarrasUnico(classe));
            }
            List<ProdutoVariacao> antigas = List.copyOf(produtoUpdate.getVariacoes());
            antigas.forEach(produtoUpdate::removerVariacao);
        } else {
            if (variacoesRequest == null || variacoesRequest.isEmpty()) {
                throw new ItemInvalidoException("Produto variável deve ter ao menos uma combinação de variação.");
            }
            validarCombinacoesDuplicadas(variacoesRequest);

            Map<Long, ProdutoVariacao> existentesPorId = new HashMap<>();
            for (ProdutoVariacao existente : produtoUpdate.getVariacoes()) {
                existentesPorId.put(existente.getId(), existente);
            }

            List<ProdutoVariacaoRequestDTO> novas = new ArrayList<>();
            for (ProdutoVariacaoRequestDTO reqVar : variacoesRequest) {
                if (reqVar.getId() != null && existentesPorId.containsKey(reqVar.getId())) {
                    List<ItemVariacao> itensOrdenados = resolverItensOrdenados(reqVar.getItensVariacaoIds());
                    ProdutoVariacao existente = existentesPorId.remove(reqVar.getId());
                    if (!existente.getSku().equals(reqVar.getSku())) {
                        validarSkuVariacaoUnico(reqVar.getSku(), classe, existente.getId());
                    }
                    existente.setClasse(classe);
                    existente.setSku(reqVar.getSku());
                    existente.setPrecoCusto(reqVar.getPrecoCusto());
                    existente.setPrecoVenda(reqVar.getPrecoVenda());
                    existente.setQuantidadeEstoque(reqVar.getQuantidadeEstoque());
                    existente.setAtivo(reqVar.isAtivo());

                    Set<Long> itemIdsDesejados = itensOrdenados.stream().map(ItemVariacao::getId).collect(Collectors.toSet());
                    List<ProdutoVariacaoItem> paraRemover = existente.getItens().stream()
                            .filter(pvi -> !itemIdsDesejados.contains(pvi.getItemVariacao().getId()))
                            .toList();
                    paraRemover.forEach(existente.getItens()::remove);

                    Set<Long> itemIdsRestantes = existente.getItens().stream()
                            .map(pvi -> pvi.getItemVariacao().getId())
                            .collect(Collectors.toSet());
                    for (ItemVariacao item : itensOrdenados) {
                        if (!itemIdsRestantes.contains(item.getId())) {
                            ProdutoVariacaoItem pvi = new ProdutoVariacaoItem();
                            pvi.setItemVariacao(item);
                            existente.adicionarItem(pvi);
                        }
                    }
                } else {
                    novas.add(reqVar);
                }
            }

            // remove as variações órfãs e força o flush do DELETE antes de criar as
            // novas — o Hibernate, por padrão, executa todos os INSERTs antes dos
            // DELETEs na mesma transação, então sem esse flush o SKU reaproveitado
            // de uma combinação recém-excluída colide com a constraint única
            // (uq_produtos_variacoes_sku) mesmo a linha antiga estando marcada para remoção.
            List<ProdutoVariacao> removidas = List.copyOf(existentesPorId.values());
            removidas.forEach(produtoUpdate::removerVariacao);
            repository.flush();

            for (ProdutoVariacaoRequestDTO reqVar : novas) {
                produtoUpdate.adicionarVariacao(montarNovaVariacao(reqVar, classe, produtoUpdate.getId()));
            }
        }

        return produtoUpdate;
    }

    // Sempre resolve a lista de grupos (mesmo vazia/nula -> lista vazia), pra
    // remover o último grupo de um produto de fato limpar a relação - antes,
    // gruposIds vazio pulava a atribuição inteira e o grupo antigo nunca saía.
    private List<Grupo> resolverGrupos(List<Long> gruposIds){
        if (grupoValidation.gruposEmpty(gruposIds)) {
            return new ArrayList<>();
        }
        List<Grupo> grupos = grupoRepository.findAllById(gruposIds);
        if (grupos.size() != gruposIds.size()) {
            throw new ObjetoNaoEncontradoException("Um ou mais grupos informados não foram encontrados.");
        }
        grupoValidation.validarTipo(grupos, TipoGrupo.PRODUTO);
        return grupos;
    }

    @Transactional
    public Produto activate(UUID id){
        Produto produto = this.findById(id);
        exigirPermissaoDaClasse(produto.getClasse());
        produto.setAtivo(true);
        produto.getVariacoes().forEach(v -> v.setAtivo(true));
        return produto;
    }

    @Transactional
    public void deactivate(UUID id){
        Produto produto = this.findById(id);
        exigirPermissaoDaClasse(produto.getClasse());
        produto.setAtivo(false);
        produto.getVariacoes().forEach(v -> v.setAtivo(false));
    }

    @Transactional
    public Produto atualizarImagem(UUID id, MultipartFile imagem){
        Produto produto = this.findById(id);
        exigirPermissaoDaClasse(produto.getClasse());
        if (produto.getImagemUrl() != null) {
            imagemStorageService.excluir(produto.getImagemUrl());
        }
        produto.setImagemUrl(imagemStorageService.salvar(id, imagem));
        return produto;
    }

    public byte[] carregarImagem(UUID id){
        Produto produto = this.findById(id);
        if (produto.getImagemUrl() == null) {
            throw new ObjetoNaoEncontradoException("Produto não possui imagem cadastrada. Id: " + id);
        }
        return imagemStorageService.carregar(produto.getImagemUrl());
    }

    @Transactional
    public void removerImagem(UUID id){
        Produto produto = this.findById(id);
        exigirPermissaoDaClasse(produto.getClasse());
        if (produto.getImagemUrl() != null) {
            imagemStorageService.excluir(produto.getImagemUrl());
            produto.setImagemUrl(null);
        }
    }
}
