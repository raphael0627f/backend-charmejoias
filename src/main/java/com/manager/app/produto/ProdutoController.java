package com.manager.app.produto;

import com.manager.app.produto.dto.PreviewVariacoesRequestDTO;
import com.manager.app.produto.dto.PreviewVariacoesResponseDTO;
import com.manager.app.produto.dto.ProdutoRequestDTO;
import com.manager.app.produto.dto.ProdutoRelacoesDTO;
import com.manager.app.produto.dto.ProdutoResponseDTO;
import com.manager.app.produto.dto.ProximoSkuProdutoResponseDTO;
import com.manager.app.produto.dto.SkuDisponivelResponseDTO;
import com.manager.app.shared.ModoBusca;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping(value="/produtos")
public class ProdutoController {

    private final ProdutoService service;
    private final ProdutoMapper mapper;
    private final ProdutoResolucaoCodigos resolucaoCodigos;

    @GetMapping
    @PreAuthorize(com.manager.app.security.Leitura.PRODUTOS)
    public ResponseEntity<Page<ProdutoResponseDTO>> findAll(
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) ModoBusca modoBusca,
            @RequestParam(required = false) Boolean ativo,
            @RequestParam(required = false) Long categoriaId,
            @RequestParam(required = false) Long fornecedorId,
            @RequestParam(required = false) List<Long> gruposIds,
            @RequestParam(required = false) ClasseProduto classe,
            @PageableDefault(size = 20, sort = "id") Pageable pageable){
        return ResponseEntity.ok(service.findAll(busca, modoBusca, ativo, categoriaId, fornecedorId, gruposIds, classe, pageable).map(mapper::toResponseDTO));
    }

    @GetMapping(value = "/proximo-sku")
    @PreAuthorize(com.manager.app.security.Leitura.CADASTRO_DE_PRODUTO)
    public ResponseEntity<ProximoSkuProdutoResponseDTO> proximoSku(
            @RequestParam(required = false) String letra,
            @RequestParam(required = false) ClasseProduto classe){
        return ResponseEntity.ok(new ProximoSkuProdutoResponseDTO(service.proximoSku(letra, classe)));
    }

    @GetMapping(value = "/sku-disponivel")
    @PreAuthorize(com.manager.app.security.Leitura.CADASTRO_DE_PRODUTO)
    public ResponseEntity<SkuDisponivelResponseDTO> skuDisponivel(
            @RequestParam String sku,
            @RequestParam(required = false) ClasseProduto classe,
            @RequestParam(required = false) UUID ignorarProdutoId,
            @RequestParam(required = false) Long ignorarProdutoVariacaoId){
        boolean disponivel = service.skuDisponivel(sku, classe, ignorarProdutoId, ignorarProdutoVariacaoId);
        return ResponseEntity.ok(new SkuDisponivelResponseDTO(sku, disponivel));
    }

    @GetMapping(value = "/busca-exata")
    @PreAuthorize(com.manager.app.security.Leitura.PRODUTOS)
    public ResponseEntity<List<ProdutoResponseDTO>> buscaExata(@RequestParam String termo, @RequestParam(required = false) ClasseProduto classe){
        return ResponseEntity.ok(service.buscarExata(termo, classe).stream().map(mapper::toResponseDTO).toList());
    }

    // colar lista de códigos no pedido: resolve em lote (mesma regra da busca exata), até 500 códigos
    @PostMapping(value = "/resolver-codigos")
    public ResponseEntity<com.manager.app.produto.dto.ResolverCodigosDTOs.Resposta> resolverCodigos(
            @RequestBody @Valid com.manager.app.produto.dto.ResolverCodigosDTOs.Request request){
        var resolucoes = resolucaoCodigos.resolver(request.codigos(), ProdutoService.classeOuPadrao(request.classe()));
        var resultados = resolucoes.stream().map(r -> {
            boolean achou = !r.produtos().isEmpty();
            String status = achou ? "ENCONTRADO" : (r.inativo() != null ? "INATIVO" : "NAO_ENCONTRADO");
            var inativo = r.inativo() == null ? null : new com.manager.app.produto.dto.ResolverCodigosDTOs.ProdutoInativo(
                    r.inativo().getId(), r.inativo().getNome(), r.inativo().getSku(), r.inativo().getCodigoBarras(), r.inativo().getReferencia());
            return new com.manager.app.produto.dto.ResolverCodigosDTOs.Resultado(r.codigo(), achou,
                    achou ? mapper.toResponseDTO(r.produtos().get(0)) : null, r.variacaoId(),
                    r.produtos().stream().map(mapper::toResponseDTO).toList(), status, inativo);
        }).toList();
        int encontrados = (int) resultados.stream().filter(x -> "ENCONTRADO".equals(x.status())).count();
        int inativos = (int) resultados.stream().filter(x -> "INATIVO".equals(x.status())).count();
        return ResponseEntity.ok(new com.manager.app.produto.dto.ResolverCodigosDTOs.Resposta(resultados, resultados.size(), encontrados,
                resultados.size() - encontrados - inativos, inativos));
    }

    @PostMapping(value = "/variacoes/preview")
    public ResponseEntity<PreviewVariacoesResponseDTO> previewVariacoes(@RequestBody @Valid PreviewVariacoesRequestDTO previewRequestDTO){
        return ResponseEntity.ok(service.previewCombinacoes(previewRequestDTO));
    }

    @GetMapping(value = "/{id}")
    @PreAuthorize(com.manager.app.security.Leitura.PRODUTOS)
    public ResponseEntity<ProdutoResponseDTO> findById(@PathVariable UUID id){
        return ResponseEntity.ok(mapper.toResponseDTO(service.findById(id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('PRODUTO_GERENCIAR', 'JOIA_GERENCIAR')")
    public ResponseEntity<ProdutoResponseDTO> create(@RequestBody @Valid ProdutoRequestDTO produtoRequestDTO){
        ProdutoRelacoesDTO relacoes = new ProdutoRelacoesDTO(produtoRequestDTO.getCategoriaId(), produtoRequestDTO.getFornecedorId(), produtoRequestDTO.getGruposIds(), produtoRequestDTO.getNcmCodigo());
        Produto produto = service.create(mapper.toEntity(produtoRequestDTO), relacoes, produtoRequestDTO.getVariacoes());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(produto.getId()).toUri();
        return ResponseEntity.created(location).body(mapper.toResponseDTO(produto));
    }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('PRODUTO_GERENCIAR', 'JOIA_GERENCIAR')")
    public ResponseEntity<ProdutoResponseDTO> update(@RequestBody @Valid ProdutoRequestDTO produtoRequestDTO){
        ProdutoRelacoesDTO relacoes = new ProdutoRelacoesDTO(produtoRequestDTO.getCategoriaId(), produtoRequestDTO.getFornecedorId(), produtoRequestDTO.getGruposIds(), produtoRequestDTO.getNcmCodigo());
        Produto produto = service.update(mapper.toEntity(produtoRequestDTO), relacoes, produtoRequestDTO.getVariacoes());
        return ResponseEntity.ok(mapper.toResponseDTO(produto));
    }

    @PutMapping(value = "activate/{id}")
    @PreAuthorize("hasAnyAuthority('PRODUTO_GERENCIAR', 'JOIA_GERENCIAR')")
    public ResponseEntity<ProdutoResponseDTO> activate(@PathVariable UUID id){
        return ResponseEntity.ok(mapper.toResponseDTO(service.activate(id)));
    }

    @DeleteMapping(value = "/{id}")
    @PreAuthorize("hasAnyAuthority('PRODUTO_GERENCIAR', 'JOIA_GERENCIAR')")
    public ResponseEntity<Void> delete(@PathVariable UUID id){
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/{id}/imagem", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('PRODUTO_GERENCIAR', 'JOIA_GERENCIAR')")
    public ResponseEntity<ProdutoResponseDTO> uploadImagem(@PathVariable UUID id, @RequestParam("imagem") MultipartFile imagem){
        return ResponseEntity.ok(mapper.toResponseDTO(service.atualizarImagem(id, imagem)));
    }

    @GetMapping(value = "/{id}/imagem/{arquivo}")
    @PreAuthorize(com.manager.app.security.Leitura.PRODUTOS)
    public ResponseEntity<byte[]> imagem(@PathVariable UUID id, @PathVariable String arquivo){
        byte[] bytes = service.carregarImagem(id);
        MediaType mediaType = switch (arquivo.substring(arquivo.lastIndexOf('.') + 1).toLowerCase()) {
            case "png" -> MediaType.IMAGE_PNG;
            case "webp" -> MediaType.parseMediaType("image/webp");
            default -> MediaType.IMAGE_JPEG;
        };
        return ResponseEntity.ok().contentType(mediaType).body(bytes);
    }

    @DeleteMapping(value = "/{id}/imagem")
    @PreAuthorize("hasAnyAuthority('PRODUTO_GERENCIAR', 'JOIA_GERENCIAR')")
    public ResponseEntity<Void> deleteImagem(@PathVariable UUID id){
        service.removerImagem(id);
        return ResponseEntity.noContent().build();
    }
}
