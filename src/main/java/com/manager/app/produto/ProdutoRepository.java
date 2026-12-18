package com.manager.app.produto;

import com.manager.app.categoria.Categoria;
import com.manager.app.fornecedor.Fornecedor;
import com.manager.app.grupo.Grupo;
import com.manager.app.ncm.Ncm;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProdutoRepository  extends JpaRepository<Produto, UUID>, JpaSpecificationExecutor<Produto> {
    Optional<Produto> findByIdAndAtivoTrue(UUID id);
    Optional<Produto> findBySkuAndClasseAndAtivoTrue(String sku, ClasseProduto classe);
    List<Produto> findAllByAtivoTrue();
    boolean existsByFornecedor(Fornecedor fornecedor);
    boolean existsByCategoria(Categoria categoria);
    boolean existsByNcm(Ncm ncm);
    boolean existsBySkuAndClasseAndIdNot(String sku, ClasseProduto classe, UUID id);
    boolean existsBySkuAndClasse(String sku, ClasseProduto classe);
    boolean existsByGrupos(Grupo grupo);
    boolean existsByCodigoBarrasAndClasse(String codigoBarras, ClasseProduto classe);

    @Query("SELECT p.sku FROM Produto p WHERE p.classe = :classe")
    List<String> findAllSkusByClasse(@Param("classe") ClasseProduto classe);

    // busca exata pra bipagem de código de barras: produto ativo cujo próprio sku/codigoBarras bate,
    // ou que tenha uma variação ativa cujo sku/codigoBarras bate - left join pra não excluir produtos
    // simples (sem variações) da comparação
    @Query("""
            select distinct p from Produto p
            left join p.variacoes v
            where p.ativo = true and p.classe = :classe
            and (
                upper(p.sku) = upper(:termo)
                or upper(p.codigoBarras) = upper(:termo)
                or (v.ativo = true and (upper(v.sku) = upper(:termo) or upper(v.codigoBarras) = upper(:termo)))
            )
            """)
    List<Produto> buscarExataPorSkuOuCodigoBarras(@Param("termo") String termo, @Param("classe") ClasseProduto classe);

    @Query("select p from Produto p where p.ativo = true and p.classe = :classe and upper(p.referencia) = upper(:termo)")
    List<Produto> buscarExataPorReferencia(@Param("termo") String termo, @Param("classe") ClasseProduto classe);

    // versão em lote da busca exata (mesma regra): SKU/código de barras do produto ou de variação ATIVA; códigos já em maiúsculas
    @Query("""
            select distinct p from Produto p
            left join p.variacoes v
            where p.ativo = true and p.classe = :classe
            and (
                upper(p.sku) in :codigos
                or upper(p.codigoBarras) in :codigos
                or (v.ativo = true and (upper(v.sku) in :codigos or upper(v.codigoBarras) in :codigos))
            )
            """)
    List<Produto> buscarExataPorSkuOuCodigoBarrasEmLote(@Param("codigos") java.util.Collection<String> codigos, @Param("classe") ClasseProduto classe);

    @Query("select p from Produto p where p.ativo = true and p.classe = :classe and upper(p.referencia) in :codigos")
    List<Produto> buscarExataPorReferenciaEmLote(@Param("codigos") java.util.Collection<String> codigos, @Param("classe") ClasseProduto classe);

    // códigos que só existem em produto INATIVO ou em variação INATIVA (resultado INATIVO do resolver-codigos); uma consulta para todos os códigos restantes
    @Query("""
            select distinct p from Produto p
            left join p.variacoes v
            where p.classe = :classe and (
               (p.ativo = false and (upper(p.sku) in :codigos or upper(p.codigoBarras) in :codigos or upper(p.referencia) in :codigos
                       or upper(v.sku) in :codigos or upper(v.codigoBarras) in :codigos))
               or (p.ativo = true and v.ativo = false and (upper(v.sku) in :codigos or upper(v.codigoBarras) in :codigos)))
            """)
    List<Produto> buscarInativosEmLote(@Param("codigos") java.util.Collection<String> codigos, @Param("classe") ClasseProduto classe);
}
