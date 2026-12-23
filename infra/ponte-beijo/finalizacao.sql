-- a Beijo criou as mesmas restrições de classe com outro nome: ficam só as da linha do tempo comum (ck_*)
ALTER TABLE produtos DROP CONSTRAINT IF EXISTS chk_produtos_classe;
ALTER TABLE produtos_variacoes DROP CONSTRAINT IF EXISTS chk_produtos_variacoes_classe;
DO $$
BEGIN
    IF (SELECT count(*) FROM pg_constraint WHERE conname IN ('ck_produtos_classe', 'ck_produtos_variacoes_classe')) <> 2 THEN
        RAISE EXCEPTION 'PONTE ABORTADA: restrições de classe não encontradas.';
    END IF;
END $$;

-- HISTÓRICO: troca as linhas V40..V47 da Beijo pela linha do tempo comum (as V1..V39 são iguais e ficam como estão)
DELETE FROM flyway_schema_history WHERE version::int >= 40;
INSERT INTO flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success)
SELECT n.versao, n.version, n.description, 'SQL', n.script, n.checksum, current_user, now(), 0, true
  FROM (VALUES
/*HISTORICO_MAIN*/
  ) AS n (versao, version, description, script, checksum)
 ORDER BY n.versao;
COMMIT;
\echo PONTE CONCLUIDA
