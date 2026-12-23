package com.manager.app.consignacao;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ConsignacaoProdutoRepository extends JpaRepository<ConsignacaoProduto, Long> {

    // totais agregados direto no banco - usado pela listagem, que não precisa (e não deve)
    // carregar os produtos completos de cada consignação, só pra somar quantidade/valor
    @Query("""
            select cp.consignacao.id as consignacaoId,
                   count(cp.id) as itensCount,
                   coalesce(sum(cp.quantidade), 0) as quantidadeTotal,
                   coalesce(sum(case when cp.extra = true then cp.quantidade else 0 end), 0) as quantidadeExtras,
                   coalesce(sum(cp.quantidade * cp.preco), 0) as valorTotal
            from ConsignacaoProduto cp
            where cp.consignacao.id in :consignacaoIds
            group by cp.consignacao.id
            """)
    List<ConsignacaoTotaisProjecao> buscarTotais(@Param("consignacaoIds") List<Long> consignacaoIds);

    // o join de categoria precisa ser explícito (left join p.categoria): navegação implícita
    // (p.categoria.nome) gera INNER JOIN por baixo dos panos e descartaria os produtos sem categoria
    @Query("""
            select cp.consignacao.id as consignacaoId,
                   coalesce(pc.nome, 'Sem categoria') as categoria,
                   sum(cp.quantidade) as quantidade
            from ConsignacaoProduto cp
            left join cp.produto p
            left join p.categoria pc
            where cp.consignacao.id in :consignacaoIds
            group by cp.consignacao.id, coalesce(pc.nome, 'Sem categoria')
            """)
    List<CategoriaQuantidadeProjecao> buscarQuantidadePorCategoria(@Param("consignacaoIds") List<Long> consignacaoIds);
}
