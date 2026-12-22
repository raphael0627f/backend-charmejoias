-- Gera conferencia.sql a partir do catálogo de um banco da Beijo ainda em V47 (só nomes de tabelas, colunas e permissões).
-- Uso: psql -X -At -d <banco em V47> -f gerar_conferencia.sql -o conferencia.sql
\pset footer off
SELECT '-- ARQUIVO GERADO por gerar_conferencia.sql. Somente leitura, só agregados. Rode ANTES e DEPOIS da ponte e compare os dois arquivos.';
SELECT '-- Uso: psql -X -q -At -h localhost -U postgres -d <banco> -f conferencia.sql -o antes.txt';
SELECT 'SET client_encoding = ''UTF8''; SET datestyle = ''ISO, YMD''; SET timezone = ''UTC''; SET default_transaction_read_only = on;';

-- uma linha por tabela existente em V47: quantidade de linhas e hash das colunas que já existiam
SELECT format('SELECT %L, count(*), md5(coalesce(string_agg(h, %L ORDER BY h), %L)) FROM (SELECT md5(ROW(%s)::text) AS h FROM %I%s) x;',
              'linhas ' || c.table_name, '', '',
              string_agg(quote_ident(c.column_name), ', ' ORDER BY c.ordinal_position), c.table_name,
              CASE c.table_name
                  -- a ponte acrescenta o perfil SUPER_ADMIN e permissões novas: compara só o que já existia
                  WHEN 'perfis' THEN ' WHERE nome <> ''SUPER_ADMIN'''
                  WHEN 'perfis_permissoes' THEN format(' WHERE permissao IN (%s)',
                      (SELECT string_agg(quote_literal(permissao), ', ' ORDER BY permissao) FROM (SELECT DISTINCT permissao FROM perfis_permissoes) p))
                  ELSE ''
              END)
  FROM information_schema.columns c
  JOIN information_schema.tables t USING (table_schema, table_name)
 WHERE c.table_schema = 'public' AND t.table_type = 'BASE TABLE' AND c.table_name <> 'flyway_schema_history'
 GROUP BY c.table_name
 ORDER BY c.table_name;

-- somas de valores e quantidades (e contagem de marcas verdadeiras) de cada coluna
SELECT format('SELECT %L, %s FROM %I;', 'soma ' || c.table_name || '.' || c.column_name,
              CASE WHEN c.data_type = 'boolean' THEN format('count(*) FILTER (WHERE %I)', c.column_name)
                   ELSE format('coalesce(sum(%I), 0)', c.column_name) END,
              c.table_name)
  FROM information_schema.columns c
  JOIN information_schema.tables t USING (table_schema, table_name)
 WHERE c.table_schema = 'public' AND t.table_type = 'BASE TABLE' AND c.table_name <> 'flyway_schema_history'
   AND (c.data_type IN ('numeric', 'boolean') OR (c.data_type IN ('integer', 'smallint', 'bigint') AND c.column_name !~ '(^id$|_id$)'))
 ORDER BY c.table_name, c.ordinal_position;
