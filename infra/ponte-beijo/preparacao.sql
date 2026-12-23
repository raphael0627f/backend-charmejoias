-- PONTE DO BANCO DA BEIJO (Flyway V47 da Beijo -> V106 da linha do tempo comum)
-- ARQUIVO GERADO por gerar_ponte.py. Não editar à mão.
-- Uso: psql -X -v ON_ERROR_STOP=1 -h localhost -U postgres -d <banco> -f ponte-beijo.sql
-- Roda numa única transação: qualquer erro desfaz tudo e o banco fica como estava.
\set ON_ERROR_STOP on
SET client_encoding = 'UTF8';
BEGIN;
SET LOCAL search_path = public;
SET LOCAL lock_timeout = '30s';

-- TRAVAS: só roda num banco exatamente em V47 da Beijo, ainda não ponteado, sem outra conexão e sem pedidos
CREATE TEMP TABLE ponte_esperado (versao int, checksum int) ON COMMIT DROP;
INSERT INTO ponte_esperado VALUES
/*HISTORICO_BEIJO*/;

DO $$
DECLARE
    divergentes bigint;
BEGIN
    IF to_regclass('flyway_schema_history_beijo_v47') IS NOT NULL THEN
        RAISE EXCEPTION 'PONTE RECUSADA: este banco já foi ponteado.';
    END IF;
    IF to_regclass('flyway_schema_history') IS NULL THEN
        RAISE EXCEPTION 'PONTE RECUSADA: banco sem histórico do Flyway.';
    END IF;
    SELECT count(*) INTO divergentes
      FROM ponte_esperado e
      FULL JOIN flyway_schema_history h ON h.version = e.versao::text AND h.checksum = e.checksum AND h.success
     WHERE e.versao IS NULL OR h.installed_rank IS NULL;
    IF divergentes > 0 THEN
        RAISE EXCEPTION 'PONTE RECUSADA: o banco não está exatamente em V47 da Beijo (% linha(s) do histórico divergem).', divergentes;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_stat_activity
                WHERE datname = current_database() AND pid <> pg_backend_pid() AND backend_type = 'client backend') THEN
        RAISE EXCEPTION 'PONTE RECUSADA: há outras conexões neste banco. Pare o sistema e feche o pgAdmin.';
    END IF;
    -- as migrações de pedidos da Charme transformam dados (status, categoria): só são seguras sem pedidos
    IF EXISTS (SELECT 1 FROM pedidos) OR EXISTS (SELECT 1 FROM pedidos_produtos) THEN
        RAISE EXCEPTION 'PONTE RECUSADA: há pedidos cadastrados, situação não ensaiada. Fale com o desenvolvedor.';
    END IF;
END $$;

-- as linhas V40..V47 da Beijo ficam guardadas para auditoria (também é a marca de banco já ponteado)
CREATE TABLE flyway_schema_history_beijo_v47 AS SELECT * FROM flyway_schema_history;

-- ESTRUTURAS DE JOIA VAZIAS: a Beijo já as removeu (V42..V44 dela), mas migrações da Charme ainda as citam.
-- Recriadas vazias, deixam a V40..V106 rodar sem alteração; a V97, a V98 e a V99 as removem em seguida.
CREATE TABLE joias AS SELECT id, sku AS codigo, referencia, nome, preco_venda, ativo, observacoes, categoria_id,
    created_at, updated_at, created_by_id, updated_by_id FROM produtos WITH NO DATA;
ALTER TABLE joias ADD PRIMARY KEY (id);
CREATE TABLE joias_grupos AS SELECT produto_id AS joia_id, grupo_id FROM produtos_grupos WITH NO DATA;
ALTER TABLE pedidos_produtos ADD COLUMN joia_id uuid;
ALTER TABLE consignacoes_produtos ADD COLUMN joia_id uuid;
ALTER TABLE pre_acertos_consignacao_produtos ADD COLUMN joia_id uuid;
ALTER TABLE acertos_consignacao_produtos ADD COLUMN joia_id uuid;
