-- Etapa 2E, fatia B: SKU e código de barras passam a ser únicos POR CLASSE.
-- Primeiro cria as novas restrições; só depois remove as antigas (se existirem). Idempotente.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM produtos_variacoes GROUP BY classe, sku HAVING COUNT(*) > 1) THEN
        RAISE EXCEPTION 'Migration V96 abortada: existem SKUs de variação repetidos dentro da mesma classe. Corrija os dados antes de migrar.';
    END IF;
    IF EXISTS (SELECT 1 FROM produtos_variacoes WHERE codigo_barras IS NOT NULL GROUP BY classe, codigo_barras HAVING COUNT(*) > 1) THEN
        RAISE EXCEPTION 'Migration V96 abortada: existem códigos de barras de variação repetidos dentro da mesma classe. Corrija os dados antes de migrar.';
    END IF;
    IF EXISTS (SELECT 1 FROM produtos WHERE codigo_barras IS NOT NULL GROUP BY classe, codigo_barras HAVING COUNT(*) > 1) THEN
        RAISE EXCEPTION 'Migration V96 abortada: existem códigos de barras de produto repetidos dentro da mesma classe. Corrija os dados antes de migrar.';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_produtos_variacoes_classe_sku'
                   AND conrelid = 'produtos_variacoes'::regclass) THEN
        ALTER TABLE produtos_variacoes ADD CONSTRAINT uq_produtos_variacoes_classe_sku UNIQUE (classe, sku);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_produtos_classe_codigo_barras'
                   AND conrelid = 'produtos'::regclass) THEN
        ALTER TABLE produtos ADD CONSTRAINT uq_produtos_classe_codigo_barras UNIQUE (classe, codigo_barras);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_produtos_variacoes_classe_codigo_barras'
                   AND conrelid = 'produtos_variacoes'::regclass) THEN
        ALTER TABLE produtos_variacoes ADD CONSTRAINT uq_produtos_variacoes_classe_codigo_barras UNIQUE (classe, codigo_barras);
    END IF;

    IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_produtos_variacoes_sku'
               AND conrelid = 'produtos_variacoes'::regclass) THEN
        ALTER TABLE produtos_variacoes DROP CONSTRAINT uq_produtos_variacoes_sku;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_produtos_codigo_barras'
               AND conrelid = 'produtos'::regclass) THEN
        ALTER TABLE produtos DROP CONSTRAINT uq_produtos_codigo_barras;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_produtos_variacoes_codigo_barras'
               AND conrelid = 'produtos_variacoes'::regclass) THEN
        ALTER TABLE produtos_variacoes DROP CONSTRAINT uq_produtos_variacoes_codigo_barras;
    END IF;
END $$;
