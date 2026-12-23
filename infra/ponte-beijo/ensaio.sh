#!/usr/bin/env bash
# Ensaio completo da ponte, do zero: clone -> conferência -> ponte -> conferência -> esquema x banco novo -> sistema no ar -> limpeza.
# Uso: PGPASSWORD=... bash ensaio.sh <pasta de trabalho> [repetições]
# Variáveis: BANCO_FONTE (nunca alterado; só serve de TEMPLATE), PORTA, PGBIN, BEIJO_MIGRATIONS
set -euo pipefail
AQUI="$(cd "$(dirname "$0")" && pwd)"; RAIZ="$(cd "$AQUI/../.." && pwd)"
mkdir -p "$1"; TRAB="$(cd "$1" && { pwd -W 2>/dev/null || pwd; })"; REP="${2:-3}"
FONTE="${BANCO_FONTE:-beijo_producao_copia}"; PORTA="${PORTA:-8098}"
export PATH="$PATH:${PGBIN:-/c/Program Files/PostgreSQL/17/bin}" PGCLIENTENCODING=UTF8
C=(-X -w -h localhost -U postgres)
PONTE=ensaio_ponte; NOVO=ensaio_novo

sql() { psql "${C[@]}" -v ON_ERROR_STOP=1 -q -At -d "$1" "${@:2}"; }
apaga() { sql postgres -c "drop database if exists $1 with (force)" >/dev/null; }
falha() { echo "FALHOU: $*"; exit 1; }
esquema() { pg_dump -w -h localhost -U postgres -d "$1" --schema-only --no-owner --no-privileges -T flyway_schema_history -T flyway_schema_history_beijo_v47 \
    | grep -v '^--\|^$\|^SET \|^SELECT pg_catalog\|^\\' ; }
porta_livre() { ! netstat -ano | grep -qE ":$PORTA .*LISTENING"; }
parar() { local pid; pid=$(netstat -ano | grep -E ":$PORTA .*LISTENING" | awk '{print $5}' | head -1); [ -n "$pid" ] && taskkill //F //PID "$pid" >/dev/null || true; }
NO_AR=0
limpar() { [ "$NO_AR" = 1 ] && parar; apaga $PONTE || true; apaga $NOVO || true; }
trap limpar EXIT

porta_livre || falha "porta $PORTA ocupada"
# o ponte-beijo.sql versionado tem de ser exatamente o que o gerador produz hoje
cp "$AQUI/ponte-beijo.sql" "$TRAB/ponte-versionada.sql"
python "$AQUI/gerar_ponte.py" "${BEIJO_MIGRATIONS:-D:/ERP/beijo/app-backend-beijo/src/main/resources/db/migration}" >/dev/null
cmp -s "$AQUI/ponte-beijo.sql" "$TRAB/ponte-versionada.sql" || falha "ponte-beijo.sql estava desatualizada: foi regerada, confira e faça o commit"
rm -rf "$TRAB/app" && mkdir -p "$TRAB/app" && cp -r "$RAIZ/src" "$RAIZ/pom.xml" "$RAIZ/mvnw" "$RAIZ/.mvn" "$TRAB/app/"
cp "$RAIZ/application-dev.properties" "$TRAB/app/"
(cd "$TRAB/app" && ./mvnw -q -DskipTests compile) || falha "compilação"

# banco de referência: só a linha do tempo da main
apaga $NOVO; sql postgres -c "create database $NOVO"
for v in $(seq 1 106); do sql $NOVO -1 -f "$RAIZ"/src/main/resources/db/migration/V${v}__*.sql >/dev/null 2>"$TRAB/erro.txt" || falha "V$v no banco novo"; done
esquema $NOVO > "$TRAB/esquema-novo.sql"

# travas e atomicidade, num clone só para isso
recusa() { # <texto esperado> <arquivo sql>
    if sql $PONTE -f "$2" >"$TRAB/recusa.log" 2>&1; then falha "deveria ter recusado: $1"; fi
    grep -q "$1" "$TRAB/recusa.log" || falha "recusa sem a mensagem esperada: $1"
    echo "trava ok: $1"
}
echo "=== travas"
apaga $PONTE; sql postgres -c "create database $PONTE template $FONTE"
sql $PONTE -f "$AQUI/conferencia.sql" > "$TRAB/antes-travas.txt"; esquema $PONTE > "$TRAB/esquema-antes.sql"
# falha provocada no fim, depois de todas as migrações: nada pode ficar
sed 's/^DELETE FROM flyway_schema_history WHERE/SELECT 1\/0;\n&/' "$AQUI/ponte-beijo.sql" > "$TRAB/ponte-falha.sql"
recusa "division by zero\|divisão por zero" "$TRAB/ponte-falha.sql"
sql $PONTE -f "$AQUI/conferencia.sql" | diff "$TRAB/antes-travas.txt" - >/dev/null || falha "a falha no meio alterou dados"
esquema $PONTE | diff "$TRAB/esquema-antes.sql" - >/dev/null || falha "a falha no meio alterou o esquema"
[ "$(sql $PONTE -c 'select count(*) from flyway_schema_history')" = 47 ] || falha "a falha no meio alterou o histórico"
echo "falha no meio: banco intacto"
# outra conexão aberta
psql "${C[@]}" -d $PONTE -c "select pg_sleep(8)" >/dev/null & sleep 2
recusa "outras conex" "$AQUI/ponte-beijo.sql"; wait
sql $PONTE -c "update flyway_schema_history set checksum = checksum + 1 where version = '47'"
recusa "exatamente em V47" "$AQUI/ponte-beijo.sql"
sql $PONTE -c "update flyway_schema_history set checksum = checksum - 1 where version = '47'"
sql $PONTE -c "insert into pedidos (tipo) values ('PRODUTO')"
recusa "pedidos cadastrados" "$AQUI/ponte-beijo.sql"

for n in $(seq 1 "$REP"); do
    echo "=== execução $n"
    apaga $PONTE; sql postgres -c "create database $PONTE template $FONTE"
    sql $PONTE -f "$AQUI/conferencia.sql" > "$TRAB/antes-$n.txt"
    ini=$(date +%s%N)
    sql $PONTE -f "$AQUI/ponte-beijo.sql" > "$TRAB/ponte-$n.log" 2>&1 || { tail -5 "$TRAB/ponte-$n.log"; falha "ponte"; }
    echo "ponte: $(( ($(date +%s%N) - ini) / 1000000 )) ms"
    sql $PONTE -f "$AQUI/conferencia.sql" > "$TRAB/depois-$n.txt"
    diff "$TRAB/antes-$n.txt" "$TRAB/depois-$n.txt" >/dev/null || falha "dados antigos mudaram (antes-$n x depois-$n)"
    echo "dados: $(grep -c '^linhas' "$TRAB/antes-$n.txt") tabelas e $(grep -c '^soma' "$TRAB/antes-$n.txt") somas idênticas"
    if sql $PONTE -f "$AQUI/ponte-beijo.sql" >"$TRAB/segunda-$n.log" 2>&1; then falha "a ponte rodou duas vezes"; fi
    grep -q "já foi ponteado" "$TRAB/segunda-$n.log" || falha "segunda execução sem a recusa esperada"
    echo "segunda execução: recusada"
    esquema $PONTE > "$TRAB/esquema-ponte-$n.sql"
    diff "$TRAB/esquema-novo.sql" "$TRAB/esquema-ponte-$n.sql" > "$TRAB/diff-esquema-$n.txt" || true
    grep '^[<>]' "$TRAB/diff-esquema-$n.txt" | diff - "$AQUI/diferencas-toleradas.txt" >"$TRAB/inesperado.txt" \
        || { cat "$TRAB/inesperado.txt"; falha "diferença de esquema não listada"; }
    echo "esquema: só as $(wc -l < "$AQUI/diferencas-toleradas.txt") linhas toleradas"
    # ADMIN: mesmas permissões que a main dá ao ADMIN
    perms="select permissao from perfis_permissoes pp join perfis p on p.id=pp.perfil_id where p.nome='ADMIN' order by 1"
    [ "$(sql $PONTE -c "$perms")" = "$(sql $NOVO -c "$perms")" ] || falha "permissões do ADMIN diferem"
    echo "ADMIN: $(sql $PONTE -c "$perms" | wc -l) permissões, iguais às do banco novo"
    sql $PONTE -c "select 'historico ' || count(*) || ' linhas, soma ' || sum(checksum::bigint) from flyway_schema_history"

    # sistema novo no ar, perfil beijo, com um usuário de TESTE criado só no clone
    porta_livre || falha "porta $PORTA ocupada"
    SENHA="T$(date +%s%N | sha256sum | cut -c1-16)"
    sql $PONTE -c "create extension if not exists pgcrypto" -c "insert into usuarios (id, usuario, senha, ativo, perfil_id) select gen_random_uuid(), 'teste_ponte', crypt('$SENHA', gen_salt('bf', 10)), true, id from perfis where nome='ADMIN'" >/dev/null
    (cd "$TRAB/app" && DB_URL=jdbc:postgresql://localhost:5432/$PONTE nohup ./mvnw -q spring-boot:run -Dspring-boot.run.profiles=dev,beijo \
        -Dspring-boot.run.jvmArguments="-Dserver.port=$PORTA -Ddevtools.restart.enabled=false" \
        -Dspring-boot.run.arguments="--app.infinitepay.fila-agendador-enabled=false --app.financeiro.recorrencia.enabled=false --backup.cron=- --app.mail.host=" > "$TRAB/app-$n.log" 2>&1 &)
    NO_AR=1
    for _ in $(seq 1 150); do grep -aqE "Started AppApplication|Application run failed|BUILD FAILURE" "$TRAB/app-$n.log" && break; sleep 2; done
    grep -aq "Started AppApplication" "$TRAB/app-$n.log" || falha "o sistema não subiu (ver app-$n.log)"
    grep -aoE "Successfully validated [0-9]+ migrations|No migration necessary" "$TRAB/app-$n.log" | tr '\n' ';'; echo
    grep -aq "Migrating schema" "$TRAB/app-$n.log" && falha "o sistema migrou algo"
    SENHA="$SENHA" PORTA="$PORTA" BANCO=$PONTE python "$AQUI/smoke.py" || falha "smoke"
    parar; NO_AR=0
    for _ in $(seq 1 30); do porta_livre && break; sleep 1; done
    apaga $PONTE
done
for n in $(seq 2 "$REP"); do
    diff "$TRAB/depois-1.txt" "$TRAB/depois-$n.txt" >/dev/null || falha "resultado da execução $n difere da 1"
    diff "$TRAB/esquema-ponte-1.sql" "$TRAB/esquema-ponte-$n.sql" >/dev/null || falha "esquema da execução $n difere da 1"
done
echo "OK: $REP execuções idênticas"
