package com.manager.app.produto;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ProdutoVariacaoRepository extends JpaRepository<ProdutoVariacao, Long> {
    boolean existsBySkuAndClasse(String sku, ClasseProduto classe);
    boolean existsBySkuAndClasseAndIdNot(String sku, ClasseProduto classe, Long id);
    boolean existsBySkuAndClasseAndProdutoIdNot(String sku, ClasseProduto classe, java.util.UUID produtoId);
    boolean existsByCodigoBarrasAndClasse(String codigoBarras, ClasseProduto classe);

    @Query("SELECT v.sku FROM ProdutoVariacao v WHERE v.classe = :classe")
    List<String> findAllSkusByClasse(@org.springframework.data.repository.query.Param("classe") ClasseProduto classe);
}
