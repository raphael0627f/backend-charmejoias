package com.manager.app.produto;

import com.manager.app.shared.exception.ObjetoExistenteException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProdutoValidation {

    private final ProdutoRepository repository;
    private final ProdutoVariacaoRepository produtoVariacaoRepository;

    public void skuExistenteCreate(String sku, ClasseProduto classe){
        if(repository.existsBySkuAndClasse(sku, classe) || produtoVariacaoRepository.existsBySkuAndClasse(sku, classe)){
            throw new ObjetoExistenteException("Já existe um produto cadastrado com este SKU: " + sku);
        }
    }
    public void skuExistenteUpdate(String sku, UUID id, ClasseProduto classe){
        if(repository.existsBySkuAndClasseAndIdNot(sku, classe, id) || produtoVariacaoRepository.existsBySkuAndClasseAndProdutoIdNot(sku, classe, id)){
            throw new ObjetoExistenteException("Já existe um produto cadastrado com este SKU: " + sku);
        }
    }
}
