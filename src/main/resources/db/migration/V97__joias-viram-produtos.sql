-- Etapa 2E, fatia C: cada joia vira um produto de classe JOIA com o MESMO id (os itens de documento passam a apontar para produtos na V98).
-- Idempotente: sem a tabela joias (esquema já unificado) não faz nada; rodar de novo não duplica. A tabela joias NÃO é removida.
DO $$
DECLARE
    faltando bigint;
BEGIN
    IF to_regclass('joias') IS NULL THEN
        RAISE NOTICE 'V97: tabela joias inexistente, nada a migrar.';
        RETURN;
    END IF;

    INSERT INTO produtos (id, sku, referencia, nome, preco_venda, ativo, observacoes, categoria_id,
                          created_at, updated_at, created_by_id, updated_by_id, tipo, quantidade_estoque, classe)
    SELECT j.id, j.codigo, j.referencia, j.nome, j.preco_venda, COALESCE(j.ativo, TRUE), j.observacoes, j.categoria_id,
           j.created_at, j.updated_at, j.created_by_id, j.updated_by_id, 'SIMPLES', 0, 'JOIA'
      FROM joias j
    ON CONFLICT (id) DO NOTHING;

    IF to_regclass('joias_grupos') IS NOT NULL THEN
        INSERT INTO produtos_grupos (produto_id, grupo_id)
        SELECT jg.joia_id, jg.grupo_id
          FROM joias_grupos jg
          JOIN produtos p ON p.id = jg.joia_id
        ON CONFLICT DO NOTHING;
    END IF;

    -- trava: nenhuma joia pode ficar sem o produto de mesmo id
    SELECT count(*) INTO faltando FROM joias j WHERE NOT EXISTS (SELECT 1 FROM produtos p WHERE p.id = j.id);
    IF faltando > 0 THEN
        RAISE EXCEPTION 'Migration V97 abortada: % joia(s) não possuem produto de mesmo id após a cópia. Nada foi alterado.', faltando;
    END IF;
END $$;
