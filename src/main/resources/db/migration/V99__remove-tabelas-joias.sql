-- Etapa 2G: remove as tabelas joias e joias_grupos, que desde a V97/V98 não são mais usadas (a joia é um produto de classe JOIA).
-- Idempotente: sem as tabelas (esquema já unificado) não faz nada; rodar de novo não tem efeito.
-- Trava de segurança: se existir joia sem produto de mesmo id (não migrada pela V97), aborta sem alterar nada.
DO $$
DECLARE
    faltando bigint;
    dependente text;
BEGIN
    IF to_regclass('joias') IS NOT NULL THEN
        SELECT count(*) INTO faltando FROM joias j WHERE NOT EXISTS (SELECT 1 FROM produtos p WHERE p.id = j.id);
        IF faltando > 0 THEN
            RAISE EXCEPTION 'Migration V99 abortada: % joia(s) não possuem produto de mesmo id (não foram migradas pela V97). Nenhuma tabela foi removida.', faltando;
        END IF;

        -- qualquer chave estrangeira externa que ainda aponte para joias impede a remoção (sem CASCADE às cegas)
        SELECT string_agg(conrelid::regclass::text || '.' || conname, ', ') INTO dependente
          FROM pg_constraint
         WHERE contype = 'f' AND confrelid = 'joias'::regclass
           AND conrelid <> 'joias_grupos'::regclass;
        IF dependente IS NOT NULL THEN
            RAISE EXCEPTION 'Migration V99 abortada: ainda existem chaves estrangeiras apontando para joias (%). Nenhuma tabela foi removida.', dependente;
        END IF;
    END IF;

    -- joias_grupos depende de joias (FK), por isso é removida primeiro
    DROP TABLE IF EXISTS joias_grupos;
    DROP TABLE IF EXISTS joias;
END $$;
