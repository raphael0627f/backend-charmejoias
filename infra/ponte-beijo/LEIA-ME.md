# Ponte do banco da Beijo (V47 para V106)

Este procedimento leva o banco de produção da Beijo à mesma linha do tempo do sistema unificado, sem apagar nem alterar os dados existentes. É executado **uma única vez**.

## Arquivos

| Arquivo | Uso |
|---|---|
| `ponte-beijo.sql` | a ponte (gerada; não editar) |
| `conferencia.sql` | conferência somente leitura, antes e depois |
| `gerar_ponte.py`, `preparacao.sql`, `finalizacao.sql`, `gerar_conferencia.sql` | origem dos dois arquivos acima (desenvolvimento) |
| `ensaio.sh`, `smoke.py`, `diferencas-toleradas.txt` | ensaio automatizado (desenvolvimento) |

No servidor, esta pasta fica em `C:\ERP\scripts\ponte-beijo` (copiada do seu computador; ver `..\servidor-beijo\LEIA-ME.md`, seção 1). Os comandos abaixo usam esse caminho. O `psql`, o `pg_dump` e os demais pedem a senha do banco a cada execução.

## O que a ponte faz

1. Recusa o banco que não esteja exatamente em V47 da Beijo, que já tenha sido ponteado, que tenha outra conexão aberta ou que tenha pedidos cadastrados.
2. Guarda o histórico atual em `flyway_schema_history_beijo_v47`.
3. Executa as migrações V40 a V106 do sistema unificado, exceto a V42 e a V50, que a Beijo já possui.
4. Regrava o `flyway_schema_history` com a linha do tempo comum.

Tudo ocorre em **uma única transação**: em caso de erro, o banco permanece como estava.

## Antes do dia da virada (obrigatório)

A ponte foi ensaiada em PostgreSQL 17. O servidor da Beijo usa PostgreSQL 18, portanto ensaie no próprio servidor, sobre uma cópia, sem parar o sistema:

```powershell
$pg = "C:\Program Files\PostgreSQL\18\bin"
$banco = "manager_erp"
cd C:\ERP\scripts\ponte-beijo
& "$pg\pg_dump.exe" -h localhost -U postgres -Fc -f C:\ERP\backups_bd\ensaio.backup $banco
& "$pg\createdb.exe" -h localhost -U postgres ponte_ensaio
& "$pg\pg_restore.exe" -h localhost -U postgres -d ponte_ensaio --exit-on-error C:\ERP\backups_bd\ensaio.backup
& "$pg\psql.exe" -X -q -At -h localhost -U postgres -d ponte_ensaio -f conferencia.sql -o ensaio-antes.txt
& "$pg\psql.exe" -X -h localhost -U postgres -d ponte_ensaio -f ponte-beijo.sql
& "$pg\psql.exe" -X -q -At -h localhost -U postgres -d ponte_ensaio -f conferencia.sql -o ensaio-depois.txt
fc.exe ensaio-antes.txt ensaio-depois.txt
& "$pg\dropdb.exe" -h localhost -U postgres ponte_ensaio
Remove-Item C:\ERP\backups_bd\ensaio.backup, ensaio-antes.txt, ensaio-depois.txt
```

O resultado esperado é `PONTE CONCLUIDA` e, na comparação, nenhuma diferença.

## Dia da virada

No servidor da Beijo, use `..\servidor-beijo\virada-beijo.ps1`, que executa os passos abaixo (guia em `..\servidor-beijo\LEIA-ME.md`). O roteiro manual permanece como referência.

Use o mesmo usuário do PostgreSQL com que o sistema se conecta ao banco, pois as tabelas novas pertencerão a quem executar a ponte.

1. **Pare o sistema** (backend e frontend) e feche o pgAdmin. O serviço do PostgreSQL permanece ligado.
2. **Faça o backup** e guarde uma segunda cópia fora do servidor:
   ```powershell
   $pg = "C:\Program Files\PostgreSQL\18\bin"
   $banco = "manager_erp"
   & "$pg\pg_dump.exe" -h localhost -U postgres -Fc -f C:\ERP\backups_bd\antes-da-ponte.backup $banco
   & "$pg\pg_restore.exe" -l C:\ERP\backups_bd\antes-da-ponte.backup | Measure-Object -Line
   ```
   Não prossiga se o segundo comando falhar.
3. **Confira antes:**
   ```powershell
   cd C:\ERP\scripts\ponte-beijo
   & "$pg\psql.exe" -X -q -At -h localhost -U postgres -d $banco -f conferencia.sql -o antes.txt
   ```
4. **Rode a ponte:**
   ```powershell
   & "$pg\psql.exe" -X -h localhost -U postgres -d $banco -f ponte-beijo.sql
   ```
   A última linha deve ser `PONTE CONCLUIDA`. Se aparecer `PONTE RECUSADA` ou `ERRO`, nada foi alterado: suba o sistema antigo e informe o desenvolvedor.
5. **Confira depois:**
   ```powershell
   & "$pg\psql.exe" -X -q -At -h localhost -U postgres -d $banco -f conferencia.sql -o depois.txt
   fc.exe antes.txt depois.txt
   ```
   Não deve haver diferença. Havendo, siga o plano de volta.
6. **Suba o sistema novo** com o perfil de produção da instalação acrescido de `beijo`. Antes, confirme: endereço e senha do banco, pasta das imagens dos impressos (`LOGO_RELATORIO_PATH`), pasta dos XMLs de NF-e (`NFE_XML_DIR`) e o frontend correspondente. No log deve constar `Successfully validated 106 migrations` (ou mais, em versões posteriores).
7. **Teste:** entre no sistema (todos precisam entrar novamente), abra clientes, produtos, joias, uma consignação e um acerto de joia, e imprima um documento de cada tipo.

**Senha do usuário `admin`:** se ainda for a senha inicial de instalação, o sistema novo exigirá a troca no primeiro acesso.

## Plano de volta

O sistema antigo **não funciona** sobre o banco ponteado. A volta consiste em restaurar o backup.

1. Pare o sistema novo e feche o pgAdmin.
2. Restaure o backup em um banco provisório e, **somente se o `pg_restore` terminar sem erro**, troque os nomes (o ponteado é preservado):
   ```powershell
   $pg = "C:\Program Files\PostgreSQL\18\bin"
   $banco = "manager_erp"
   & "$pg\createdb.exe" -h localhost -U postgres -T template0 -E UTF8 "${banco}_volta"
   & "$pg\pg_restore.exe" -h localhost -U postgres -d "${banco}_volta" --exit-on-error C:\ERP\backups_bd\antes-da-ponte.backup
   if ($LASTEXITCODE -ne 0) { Write-Host "A restauracao falhou: NAO troque os nomes." -ForegroundColor Red }
   else {
       & "$pg\psql.exe" -h localhost -U postgres -d postgres -c "ALTER DATABASE $banco RENAME TO ${banco}_ponteado"
       & "$pg\psql.exe" -h localhost -U postgres -d postgres -c "ALTER DATABASE ${banco}_volta RENAME TO $banco"
   }
   ```
3. Suba o sistema antigo e confira o acesso.

Tudo o que for lançado no sistema novo **não volta** com o backup. Decida pela volta no mesmo dia, antes de liberar o uso geral; depois disso, trate problemas corrigindo o sistema novo.

## Ensaio automatizado (desenvolvimento)

```bash
PGPASSWORD=... bash infra/ponte-beijo/ensaio.sh <pasta de trabalho> 3
```

Clona `beijo_producao_copia` (nunca alterado), testa as travas e a atomicidade, roda a ponte, compara dados e esquema, sobe o sistema com o perfil `beijo` e chama as rotas principais. Apaga os bancos `ensaio_ponte` e `ensaio_novo` ao final.

Ao mudar `preparacao.sql` ou `finalizacao.sql`, rode `python gerar_ponte.py <pasta db/migration da Beijo>` e faça o commit do `ponte-beijo.sql`.

## Diferenças de esquema toleradas

Em relação a um banco novo criado pelo sistema unificado (`diferencas-toleradas.txt`):

- `clientes.celular` é `varchar(50)` na Beijo e `varchar(20)` no banco novo. Já era assim antes da ponte; reduzir poderia cortar dados.
- Restrições `CHECK` de três tabelas do SPC aparecem escritas de outra forma, com o mesmo significado (já era assim no banco restaurado).
- Existe a tabela extra `flyway_schema_history_beijo_v47`, com o histórico anterior.
