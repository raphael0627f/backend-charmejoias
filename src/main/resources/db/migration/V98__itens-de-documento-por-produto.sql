-- Etapa 2E, fatia C: os itens de pedido, consignação, pré-acerto e acerto passam a usar SOMENTE produto_id.
-- joia_id (e suas FKs/checks) deixa de existir. Idempotente: onde joia_id já não existe (esquema unificado) não faz nada.
-- ATENÇÃO: DROP COLUMN é irreversível sem backup do banco.
DO $$
DECLARE
    tabela text;
    restricao record;
    pendentes bigint;
    nulos bigint;
BEGIN
    FOREACH tabela IN ARRAY ARRAY['pedidos_produtos', 'consignacoes_produtos', 'pre_acertos_consignacao_produtos', 'acertos_consignacao_produtos'] LOOP
        IF EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = current_schema() AND table_name = tabela AND column_name = 'joia_id') THEN

            -- 1) remove os checks que dependem de joia_id (chk_pedidos_produtos_item e chk_consignacoes_produtos_item)
            FOR restricao IN
                SELECT c.conname FROM pg_constraint c
                 WHERE c.conrelid = format('%I', tabela)::regclass AND c.contype = 'c'
                   AND pg_get_constraintdef(c.oid) LIKE '%joia_id%'
            LOOP
                EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', tabela, restricao.conname);
            END LOOP;

            -- 2) o item de joia passa a apontar para o produto de mesmo id
            EXECUTE format('UPDATE %I SET produto_id = joia_id WHERE joia_id IS NOT NULL AND produto_id IS NULL', tabela);

            -- 3) trava: todo item com joia_id precisa ter, agora, produto_id igual e existente
            EXECUTE format('SELECT count(*) FROM %I t WHERE t.joia_id IS NOT NULL AND (t.produto_id IS DISTINCT FROM t.joia_id '
                           'OR NOT EXISTS (SELECT 1 FROM produtos p WHERE p.id = t.joia_id))', tabela) INTO pendentes;
            IF pendentes > 0 THEN
                RAISE EXCEPTION 'Migration V98 abortada: % item(ns) de % apontam para joia sem produto correspondente. Nada foi alterado.', pendentes, tabela;
            END IF;

            -- 4) remove as FKs de joia_id e a coluna
            FOR restricao IN
                SELECT c.conname FROM pg_constraint c
                 WHERE c.conrelid = format('%I', tabela)::regclass AND c.contype = 'f'
                   AND c.conkey = ARRAY[(SELECT a.attnum FROM pg_attribute a WHERE a.attrelid = c.conrelid AND a.attname = 'joia_id')]
            LOOP
                EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', tabela, restricao.conname);
            END LOOP;
            EXECUTE format('ALTER TABLE %I DROP COLUMN joia_id', tabela);
        END IF;
    END LOOP;

    -- 5) item de consignação sempre tem produto (pedido continua aceitando item avulso, sem produto)
    SELECT count(*) INTO nulos FROM consignacoes_produtos WHERE produto_id IS NULL;
    IF nulos > 0 THEN
        RAISE EXCEPTION 'Migration V98 abortada: % item(ns) de consignação sem produto. Nada foi alterado.', nulos;
    END IF;
    ALTER TABLE consignacoes_produtos ALTER COLUMN produto_id SET NOT NULL;
END $$;
