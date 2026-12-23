# Servidor da Beijo: preparação, virada e atualizações

A Beijo passa a ser montada como a Charme: o servidor não recebe código-fonte nem faz build; baixa o jar e o pacote do frontend publicados pelo GitHub, dos repositórios **do sistema unificado** (`backend-charmejoias` e `frontend-charmejoias`).

Todos os comandos são em **PowerShell como Administrador**. Cada seção que executa scripts começa com `Set-ExecutionPolicy -Scope Process Bypass`: ele vale só para a janela aberta, e sem ele o Windows recusa o script.

## Arquivos

| Arquivo | Uso |
|---|---|
| `atualizar-sistema.bat` | o da Charme, sem mudanças |
| `atualizar-sistema.ps1` | o da Charme, lendo de `configuracao.ps1` a porta do site e o endereço do backend |
| `atualizar-backend.ps1` | o da Charme, **e além disso** chama o backend depois de reiniciar e volta ao jar anterior se ele não responder |
| `atualizar-frontend.ps1` | o da Charme, com porta 80 e o ajuste do endereço do backend |
| `ajustar-frontend.ps1` | troca o endereço do backend gravado no pacote (ver abaixo) |
| `virada-beijo.ps1` | a virada, uma única vez |
| `voltar-virada.ps1` | plano de volta |
| `configuracao.ps1`, `comum.ps1` | parâmetros e funções da virada |
| `teste\` | ensaio de desenvolvimento; **não usar no servidor** |

### Por que o frontend precisa de ajuste

O pacote publicado grava, no momento do build, o endereço do backend: `http://localhost:8081`, que é o da Charme. O backend da Beijo responde em **8080** (o aplicativo Android também usa essa porta). Alterar variável de ambiente ou `.env.production` no servidor não muda o que foi gravado. Por isso `ajustar-frontend.ps1` troca o endereço nos três arquivos do pacote; `atualizar-frontend.ps1` já o executa sozinho.

O servidor do site também consulta `BACKEND_URL` em execução (o padrão é `http://localhost:8080`). Com o backend na porta 8080, nada mais é necessário. Se um dia o `server.port` mudar: preencha `UrlBackend` em `configuracao.ps1`, rode `ajustar-frontend.ps1 -BackendUrl ...`, acrescente `BACKEND_URL=...` no `AppEnvironmentExtra` do serviço `erp-frontend` e avise quem usa o aplicativo Android.

## 1. Antes de tudo

1. **Publicação:** o GitHub só publica o que está na `main` dos repositórios da Charme. As alterações da Beijo precisam estar publicadas; a virada recusa um jar sem elas. Atenção: um push na `main` também gera a versão que a Charme baixa.
2. **Token:** crie no GitHub um token fine-grained, somente leitura (`Contents: Read-only`), para os dois repositórios da Charme. Ele permite ler o código desses repositórios a partir deste servidor. Grave-o **pelo `Read-Host`**, para que não fique no histórico do PowerShell:
   ```powershell
   $token = Read-Host "Cole o token e tecle Enter"
   [Environment]::SetEnvironmentVariable("ERP_GITHUB_TOKEN", $token, "Machine")
   Remove-Variable token
   ```
   Feche e abra o PowerShell.
3. **Scripts:** o servidor não tem código-fonte. No **seu computador**, no repositório `backend-charmejoias` clonado (pasta `app-backend-charmejoais`), copie por pendrive ou rede as pastas `infra\servidor-beijo` e `infra\ponte-beijo` para dentro de `C:\ERP\scripts` do servidor. Use a `main` já com esta entrega (antes do merge, a branch `feat/ponte-beijo`). O resultado precisa ser:
   ```
   C:\ERP\scripts\servidor-beijo\virada-beijo.ps1
   C:\ERP\scripts\ponte-beijo\ponte-beijo.sql
   ```
   Confira:
   ```powershell
   Test-Path C:\ERP\scripts\servidor-beijo\virada-beijo.ps1, C:\ERP\scripts\ponte-beijo\ponte-beijo.sql    # os dois True
   ```
4. **Confira o que já existe:**
   ```powershell
   $java = ((nssm get erp-backend Application) -join "") -replace "`0", ""
   & $java -version                                      # precisa ser 21 ou superior (os logs atuais mostram 21.0.7)
   node --version                                # 20.9 ou superior (o build usa 20.19)
   & "C:\Program Files\PostgreSQL\18\bin\psql.exe" --version
   Get-ChildItem C:\ERP\relatorio\*.png          # cabecalho e rodape SemiJoias e SexShop
   ```
5. **Parâmetros:** revise `configuracao.ps1` (pasta, serviços, porta 80).

### Preparação do backend (só se necessário)

```powershell
nssm get erp-backend Application
nssm get erp-backend AppDirectory
nssm get erp-backend AppParameters
```

O formato esperado, igual ao da Charme, é: `java.exe`, pasta `C:\ERP\backend` e `-jar erp-manager.jar --spring.profiles.active=prod`. Sendo esse o caso, **não faça nada**: a virada troca o perfil para `prod,beijo`. Se for diferente (por exemplo, um `.bat`), anote os valores atuais e ajuste uma única vez:

```powershell
nssm set erp-backend AppDirectory C:\ERP\backend
nssm set erp-backend AppParameters "-jar C:\ERP\backend\erp-manager.jar --spring.profiles.active=prod"
```

## 2. Preparação do frontend (qualquer dia antes, sem parar nada)

```powershell
Set-ExecutionPolicy -Scope Process Bypass
New-Item -ItemType Directory -Force C:\ERP\frontend\build, C:\ERP\frontend\logs, C:\ERP\backup | Out-Null

$token = [Environment]::GetEnvironmentVariable("ERP_GITHUB_TOKEN", "Machine")
$json = curl.exe -sS -f -H "Authorization: Bearer $token" "https://api.github.com/repos/raphael0627f/frontend-charmejoias/releases/tags/latest" | ConvertFrom-Json
$id = ($json.assets | Where-Object name -eq "erp-frontend.zip").id
curl.exe -sS -f -L -H "Authorization: Bearer $token" -H "Accept: application/octet-stream" -o C:\ERP\erp-frontend.zip "https://api.github.com/repos/raphael0627f/frontend-charmejoias/releases/assets/$id"

tar.exe -xf C:\ERP\erp-frontend.zip -C C:\ERP\frontend\build
Test-Path C:\ERP\frontend\build\server.js, C:\ERP\frontend\build\.next\static      # os dois True
Remove-Item C:\ERP\erp-frontend.zip
C:\ERP\scripts\servidor-beijo\ajustar-frontend.ps1
```

A pasta atual do frontend (código-fonte e `node_modules`) permanece intacta: é o caminho de volta.

## 3. Ensaio no próprio servidor

1. Ensaie a ponte sobre uma **cópia** do banco: seção "Antes do dia da virada" de `C:\ERP\scripts\ponte-beijo\LEIA-ME.md`. É obrigatório: a ponte foi ensaiada em PostgreSQL 17, e o servidor usa o 18.
2. Simule a virada (verifica tudo e baixa o jar; não para nem altera nada):
   ```powershell
   Set-ExecutionPolicy -Scope Process Bypass
   cd C:\ERP\scripts\servidor-beijo
   .\virada-beijo.ps1 -Simular
   ```
   Nessa fase é normal o aviso de que o serviço do site ainda não foi preparado.

## 4. Dia da virada (fora do expediente)

**4.1. Guarde a configuração atual do site** (é o caminho de volta):

O trecho abaixo **não sobrescreve** uma cópia já feita, nem guarda a configuração nova no lugar da antiga:

```powershell
$copia = "C:\ERP\backup\frontend-antigo.json"
$antigo = @{}
foreach ($n in "Application", "AppDirectory", "AppParameters", "AppEnvironmentExtra") {
    $antigo[$n] = @(nssm get erp-frontend $n | ForEach-Object { $_ -replace "`0", "" } | Where-Object { $_ })
}
if (Test-Path $copia) { Write-Host "Ja existe $copia; nada foi sobrescrito." -ForegroundColor Yellow }
elseif (($antigo.AppParameters -join " ") -match "server\.js") { Write-Host "O servico ja esta no formato novo; nada foi gravado." -ForegroundColor Red }
else {
    $antigo | ConvertTo-Json | Set-Content $copia -Encoding UTF8
    nssm dump erp-frontend | Set-Content C:\ERP\backup\nssm-erp-frontend.txt
}
Get-Content $copia        # confira: AppParameters com "next start -p 80"
```

**4.2. Aponte o serviço para o pacote** (o site sai do ar aqui). **Não inicie o serviço**: a virada o faz.

```powershell
nssm stop erp-frontend
nssm set erp-frontend AppDirectory C:\ERP\frontend\build
nssm set erp-frontend AppParameters server.js
nssm set erp-frontend AppEnvironmentExtra PORT=80 HOSTNAME=0.0.0.0
nssm set erp-frontend AppStdout C:\ERP\frontend\logs\stdout.log
nssm set erp-frontend AppStderr C:\ERP\frontend\logs\stderr.log
nssm get erp-frontend AppEnvironmentExtra     # devem aparecer PORT e HOSTNAME
nssm get erp-frontend Application             # deve ser o node.exe
```

Se aparecer só uma variável, use `nssm edit erp-frontend`, aba **Environment**, uma por linha. Se o `Application` não for o `node.exe`:

```powershell
nssm set erp-frontend Application (Get-Command node.exe).Source
```

**4.3. Execute a virada** e digite `VIRAR` quando solicitado:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
cd C:\ERP\scripts\servidor-beijo
.\virada-beijo.ps1
```

O script confere o ambiente, baixa o jar, para os serviços, faz e verifica o backup, roda a ponte com conferência antes e depois, instala o jar, ajusta o serviço do backend (perfil `prod,beijo` e as pastas; nenhum segredo vai para o serviço), sobe o backend, atualiza e sobe o site e testa o login. Ele termina com `VIRADA CONCLUIDA` e informa a pasta de guarda (`C:\ERP\backup\virada-...`).

- Erro **antes** da ponte: o banco não foi alterado e o backend antigo é religado. Devolva o serviço do site (comandos da seção 6).
- Erro **depois** da ponte: não religue o sistema antigo; siga a seção 6.

**Cuidado com a pasta de guarda:** `C:\ERP\backup\virada-...` contém cópia do `application-prod.properties` (senha do banco, chaves), a configuração dos serviços e os XMLs do SPC (`storage`). O backup do banco em `C:\ERP\backups_bd` contém os dados dos clientes. Não envie essas pastas a ninguém nem as deixe compartilhadas na rede; apague a guarda quando a volta não for mais necessária.

## 5. Testes depois da virada

- Abrir `http://<IP do servidor>` em um computador e em um celular; conferir logo e cores da Beijo.
- Entrar com o `admin`. Se ainda usar a senha inicial de instalação, o sistema **obriga a troca**. Se já não usar, troque mesmo assim caso a senha seja conhecida por muitos.
- Todos os usuários precisam entrar novamente.
- Conferir clientes, produtos, joias, uma consignação, um pré-acerto, um acerto e um acerto de joia.
- Imprimir: impresso de consignação (Sex Shop e Semi Joias, com e sem cliente), relatório do acerto de joia e etiquetas (inclusive a Lingerie) nas impressoras reais.
- Lançar uma consignação de teste e cancelá-la.
- Nota fiscal e SPC, se usados.
- Aplicativo Android: entrar e consultar.
- Menu: conferir se os módulos exibidos são os desejados (ver abaixo).
- Backup: conferir o arquivo novo em `C:\ERP\backups_bd`.

### Super administrador

O super administrador abre somente o painel de configuração. Crie-o **depois** da virada, sem gravar senha em arquivo:

1. Em um computador que **não** seja o servidor, em um banco de teste:
   ```sql
   CREATE EXTENSION IF NOT EXISTS pgcrypto;
   SELECT crypt('SENHA_LONGA_COM_LETRAS_E_NUMEROS', gen_salt('bf', 12));
   ```
2. No servidor, abra o `psql` do banco `manager_erp` (ele pede a senha do banco) e cole o comando abaixo, trocando somente o usuário e o hash (o resultado do passo 1, que começa com `$2a$12$`):
   ```powershell
   & "C:\Program Files\PostgreSQL\18\bin\psql.exe" -h localhost -U postgres -d manager_erp
   ```
   ```sql
   INSERT INTO usuarios (id, usuario, senha, primeiro_nome, perfil_id, ativo, created_at, updated_at)
   SELECT gen_random_uuid(), 'NOME_DO_USUARIO', 'HASH_AQUI', 'Suporte', p.id, TRUE, now(), now()
   FROM perfis p
   WHERE p.nome = 'SUPER_ADMIN'
     AND NOT EXISTS (SELECT 1 FROM usuarios u JOIN perfis pf ON pf.id = u.perfil_id WHERE pf.nome = 'SUPER_ADMIN')
     AND NOT EXISTS (SELECT 1 FROM usuarios WHERE usuario = 'NOME_DO_USUARIO');
   ```

## 6. Plano de volta

```powershell
Set-ExecutionPolicy -Scope Process Bypass
cd C:\ERP\scripts\servidor-beijo
.\voltar-virada.ps1 -Estado "C:\ERP\backup\virada-AAAAMMDD-HHMMSS"
```

Digite `VOLTAR`. O script restaura o backup da virada **em um banco provisório** e só troca os nomes depois de a restauração terminar bem (o banco ponteado fica renomeado, não é apagado). Depois devolve o jar, a pasta `storage` e o serviço do backend, confere se o backend antigo respondeu e mostra os comandos para devolver o serviço do site.

Se ele parar com `ERRO`, leia a mensagem, corrija a causa (por exemplo, feche o pgAdmin ou libere espaço em disco) e **execute o mesmo comando de novo**. Não religue o sistema antigo à mão. Um banco `manager_erp_volta_...` que sobre de uma tentativa falha está incompleto e pode ser apagado depois.

Em resumo, para o site:

```powershell
nssm stop erp-frontend
nssm set erp-frontend AppDirectory <valor antigo>
nssm set erp-frontend AppParameters "node_modules\next\dist\bin\next start -p 80"
nssm reset erp-frontend AppEnvironmentExtra
nssm start erp-frontend
```

Se a virada falhou **antes** de criar a pasta de guarda ou antes da ponte, basta devolver o serviço do site com os comandos acima. Nada do que for lançado no sistema novo volta junto com o backup: decida no mesmo dia, antes de liberar o uso.

## 7. Atualizações depois da virada

Como na Charme: dê duplo clique em `C:\ERP\scripts\servidor-beijo\atualizar-sistema.bat` e escolha Backend, Frontend ou ambos.

Como os da Charme, os scripts **não fazem backup do banco** antes da troca. Quando a versão nova alterar o banco, faça antes:

```powershell
& "C:\Program Files\PostgreSQL\18\bin\pg_dump.exe" -h localhost -U postgres -Fc -f "C:\ERP\backups_bd\antes-atualizacao-$(Get-Date -Format yyyyMMdd-HHmm).backup" manager_erp
```

A volta automática troca só o jar ou a pasta do site; ela não desfaz alterações no banco.

## Propriedades do `application-prod.properties`

O arquivo atual da Beijo **continua valendo e não é alterado**. Nenhuma propriedade nova é obrigatória para o sistema subir. Para acrescentar, se desejar:

| Propriedade | Se faltar | Sugestão |
|---|---|---|
| `app.seguranca.segredo-criptografia` | as senhas guardadas na tela (e-mail) são cifradas com o `jwt.secret`; se ele mudar, precisam ser digitadas de novo | definir um valor longo e aleatório **antes** de configurar o e-mail, e nunca mais mudar |
| `app.modulos.<nome>` (`pedidos`, `agenda`, `planejador-rota`, `fluxo-caixa`, `financeiro`, `infinitepay`, `nota-fiscal`, `spc`, `montagem`, `mostruario`, `indicadores`, `backup`) | **todos ligados**; `joias` é ligado pelo perfil `beijo` | desligar o que a Beijo não usa (também possível no painel do super administrador) |
| `app.mail.*` (`MAIL_HOST` etc.) | envio de e-mail desligado até configurar na tela | configurar pela tela |
| `app.storage.produtos-imagens-dir`, `financeiro-anexos-dir`, `spc-xml-dir` | pasta `storage\` dentro de `C:\ERP\backend` | manter; incluir no backup do servidor |
| `app.superadmin.usuario` / `.senha` | nenhum super administrador é criado sozinho | deixar sem; usar o `INSERT` acima |

As pastas `relatorio`, `NFe XML` e `fontes` são informadas pela virada como variáveis do serviço (`LOGO_RELATORIO_PATH`, `NFE_XML_DIR`, `FONTES_PATH`). A virada copia a fonte Comic Sans do Windows para `C:\ERP\fontes`.
