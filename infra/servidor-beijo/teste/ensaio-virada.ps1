<#
Ensaio dos scripts do servidor, nesta maquina: monta um "C:\ERP" de mentira sobre um CLONE do banco da Beijo, com o jar antigo
de verdade, e executa simulacao, falha antes da ponte, virada, atualizacoes (com volta automatica) e o plano de volta.
    $env:PGPASSWORD = ...
    .\ensaio-virada.ps1 -Trabalho <pasta> -Pacotes <pasta com erp-manager.jar e erp-frontend.zip> -JarAntigo <erp-manager.jar da Beijo> -Imagens <pasta relatorio>
#>
param(
    [Parameter(Mandatory = $true)][string]$Trabalho,
    [Parameter(Mandatory = $true)][string]$Pacotes,
    [Parameter(Mandatory = $true)][string]$JarAntigo,
    [Parameter(Mandatory = $true)][string]$Imagens,
    [string]$Fonte = "beijo_producao_copia",
    [string]$PgBin = "C:\Program Files\PostgreSQL\17\bin",
    [int]$PortaBackend = 8098,
    [int]$PortaSite = 8097
)
$ErrorActionPreference = "Stop"
$origem = Split-Path $PSScriptRoot -Parent
$scripts = Join-Path $Trabalho "scripts"
$banco = "ensaio_virada"
$env:PGCLIENTENCODING = "UTF8"

function Sql([string]$db, [string]$q) { & "$PgBin\psql.exe" -X -w -h localhost -U postgres -d $db -At -q -v ON_ERROR_STOP=1 -c $q }
function Conferir($condicao, $texto) { if (-not $condicao) { throw "FALHOU: $texto" }; Write-Host "  ok: $texto" -ForegroundColor Green }
function Rodar([string]$script, [hashtable]$p) {
    $global:LASTEXITCODE = 0
    $argumentos = @(foreach ($k in $p.Keys) { if ($p[$k] -eq $true) { "-$k" } else { "-$k"; $p[$k] } })
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $Trabalho "lancar.ps1") (Join-Path $scripts $script) @argumentos | Out-Host
    return $LASTEXITCODE
}
function Parar-Tudo { foreach ($s in "erp-frontend", "erp-backend") { & "$PSScriptRoot\nssm-falso.ps1" stop $s | Out-Null } }
function Apagar-Bancos {
    foreach ($d in @(Sql "postgres" "select datname from pg_database where datname like 'ensaio_virada%'")) { if ($d) { Sql "postgres" "drop database $d with (force)" } }
}
function Status([string]$url) { try { (Invoke-WebRequest -UseBasicParsing $url -TimeoutSec 20).StatusCode } catch { 0 } }

if (@($PortaBackend, $PortaSite) | Where-Object { Get-NetTCPConnection -State Listen -LocalPort $_ -ErrorAction SilentlyContinue }) { throw "Porta de ensaio ocupada." }
$raiz = Join-Path $Trabalho "ERP"
if (Test-Path $raiz) { Remove-Item $raiz -Recurse -Force }
$env:NSSM_FALSO_DIR = Join-Path $Trabalho "nssm"
if (Test-Path $env:NSSM_FALSO_DIR) { Remove-Item $env:NSSM_FALSO_DIR -Recurse -Force }
foreach ($d in "$raiz\backend", "$raiz\frontend", "$raiz\relatorio", "$raiz\NFe XML", $env:NSSM_FALSO_DIR) { New-Item -ItemType Directory -Force $d | Out-Null }
Copy-Item "$Imagens\*.png" "$raiz\relatorio"
Copy-Item $JarAntigo "$raiz\backend\erp-manager.jar"
$segredo = [guid]::NewGuid().ToString("N") + [guid]::NewGuid().ToString("N")
@"
spring.datasource.url=jdbc:postgresql://localhost:5432/$banco
spring.datasource.username=postgres
spring.datasource.password=$env:PGPASSWORD
server.port=$PortaBackend
jwt.secret=$segredo
backup.diretorio=../backups_bd
backup.cron=-
backup.ao-iniciar=false
app.infinitepay.fila-agendador-enabled=false
app.financeiro.recorrencia.enabled=false
"@ | Set-Content "$raiz\backend\application-prod.properties" -Encoding ASCII
# "site antigo": um servidor minimo que aceita -p, como o next start de hoje
'const p=process.argv[process.argv.indexOf("-p")+1];require("http").createServer((q,r)=>r.end("antigo")).listen(p)' | Set-Content "$raiz\frontend\antigo.js" -Encoding ASCII
New-Item -ItemType Directory -Force $scripts | Out-Null
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($f in Get-ChildItem $origem -File) {
    $texto = [IO.File]::ReadAllText($f.FullName).Replace("#Requires -RunAsAdministrator", "").Replace("if (-not `$principal.IsInRole", "if (`$false -and -not `$principal.IsInRole").Replace("C:\ERP", $raiz).Replace('[int]$Porta = 80,', "[int]`$Porta = $PortaSite,").Replace("http://localhost:8080", "http://localhost:$PortaBackend")
    [IO.File]::WriteAllText((Join-Path $scripts $f.Name), $texto, $utf8)
}
Copy-Item (Join-Path $origem "..\ponte-beijo\ponte-beijo.sql"), (Join-Path $origem "..\ponte-beijo\conferencia.sql") $scripts
# substitutos do GitHub (curl), do nssm e do Get-Service, carregados antes de cada script
@"
`$env:ERP_GITHUB_TOKEN = 'ensaio'
`$env:NSSM_FALSO_DIR = '$env:NSSM_FALSO_DIR'
function global:nssm { & '$PSScriptRoot\nssm-falso.ps1' @args }
function global:Get-Service { `$estado = & '$PSScriptRoot\nssm-falso.ps1' status `$args[0]; [pscustomobject]@{ Status = `$(if (`$estado -match 'RUNNING') { 'Running' } else { 'Stopped' }) } }
function global:curl.exe {
    `$global:LASTEXITCODE = 0
    `$url = `$args[`$args.Count - 1]
    `$pacotes = `$env:PACOTES_ENSAIO
    if (`$url -match 'releases/tags/latest') { return '{"name":"ensaio","body":"local","assets":[{"id":1,"name":"erp-manager.jar"},{"id":2,"name":"erp-frontend.zip"}]}' }
    `$nome = if (`$url -match 'assets/1`$') { 'erp-manager.jar' } else { 'erp-frontend.zip' }
    `$destino = `$args[[array]::IndexOf(`$args, '-o') + 1]
    Copy-Item (Join-Path `$pacotes `$nome) `$destino -Force
}
`$resto = @{}
for (`$i = 1; `$i -lt `$args.Count; `$i++) {
    `$nome = `$args[`$i].TrimStart('-')
    if (`$i + 1 -lt `$args.Count -and -not "`$(`$args[`$i + 1])".StartsWith('-')) { `$resto[`$nome] = `$args[`$i + 1]; `$i++ } else { `$resto[`$nome] = `$true }
}
`$global:LASTEXITCODE = 0
& `$args[0] @resto
exit `$LASTEXITCODE
"@ | Set-Content (Join-Path $Trabalho "lancar.ps1") -Encoding UTF8
$env:PACOTES_ENSAIO = $Pacotes
$java = (Get-Command java.exe).Source
$node = (Get-Command node.exe).Source
@{ Application = $java; AppDirectory = "$raiz\backend"; AppParameters = "-jar erp-manager.jar --spring.profiles.active=prod"; AppEnvironmentExtra = @(); Pid = 0 } |
    ConvertTo-Json | Set-Content "$env:NSSM_FALSO_DIR\erp-backend.json" -Encoding UTF8
@{ Application = $node; AppDirectory = "$raiz\frontend"; AppParameters = "antigo.js start -p $PortaSite"; AppEnvironmentExtra = @(); Pid = 0 } |
    ConvertTo-Json | Set-Content "$env:NSSM_FALSO_DIR\erp-frontend.json" -Encoding UTF8
$cfg = Join-Path $Trabalho "configuracao-ensaio.ps1"
@"
`$c = & '$scripts\configuracao.ps1'
`$c.PortaFrontend = $PortaSite
`$c.Raiz = '$raiz'; `$c.Nssm = '$PSScriptRoot\nssm-falso.ps1'; `$c.PgBin = '$PgBin'; `$c.PacotesLocais = '$Pacotes'
`$c.ExigirAdministrador = `$false; `$c.TimeoutSubidaSegundos = 90
`$c
"@ | Set-Content $cfg -Encoding UTF8

try {
    Apagar-Bancos
    Sql "postgres" "create database $banco template $Fonte"
    $jarOriginal = (Get-FileHash "$raiz\backend\erp-manager.jar").Hash
    $backendOriginal = Get-Content -Raw "$env:NSSM_FALSO_DIR\erp-frontend.json"
    foreach ($s in "erp-backend", "erp-frontend") { & "$PSScriptRoot\nssm-falso.ps1" start $s | Out-Null }
    Start-Sleep 25
    Conferir ((Status "http://127.0.0.1:$PortaSite/") -eq 200) "sistema antigo no ar"

    function Preparar-Site {
        $velho = @{}
        foreach ($n in "Application", "AppDirectory", "AppParameters", "AppEnvironmentExtra") { $velho[$n] = @(& "$PSScriptRoot\nssm-falso.ps1" get erp-frontend $n) }
        New-Item -ItemType Directory -Force "$raiz\backup", "$raiz\frontend\build" | Out-Null
        $velho | ConvertTo-Json | Set-Content "$raiz\backup\frontend-antigo.json" -Encoding UTF8
        & "$env:SystemRoot\System32\tar.exe" -xf "$Pacotes\erp-frontend.zip" -C "$raiz\frontend\build"
        & (Join-Path $scripts "ajustar-frontend.ps1") -AppDir "$raiz\frontend\build"
        & "$PSScriptRoot\nssm-falso.ps1" stop erp-frontend
        & "$PSScriptRoot\nssm-falso.ps1" set erp-frontend AppDirectory "$raiz\frontend\build"
        & "$PSScriptRoot\nssm-falso.ps1" set erp-frontend AppParameters server.js
        & "$PSScriptRoot\nssm-falso.ps1" set erp-frontend AppEnvironmentExtra "PORT=$PortaSite" "HOSTNAME=0.0.0.0"
    }

    Write-Host "`n### 0. sem a preparacao do site"
    Conferir ((Rodar "virada-beijo.ps1" @{ Config = $cfg; Confirmado = $true }) -ne 0) "recusa sem o pacote do site"
    New-Item -ItemType Directory -Force "$raiz\frontend\build" | Out-Null
    & "$env:SystemRoot\System32\tar.exe" -xf "$Pacotes\erp-frontend.zip" -C "$raiz\frontend\build"
    & (Join-Path $scripts "ajustar-frontend.ps1") -AppDir "$raiz\frontend\build" -BackendUrl "http://localhost:$PortaBackend"
    Conferir ((Rodar "virada-beijo.ps1" @{ Config = $cfg; Simular = $true }) -eq 0) "simulacao aceita o servico ainda no modo antigo, avisando"
    Conferir ((Rodar "virada-beijo.ps1" @{ Config = $cfg; Confirmado = $true }) -ne 0 -and (Sql $banco "select max(version::int) from flyway_schema_history") -eq "47") "virada recusa o servico nao preparado"
    Preparar-Site

    Write-Host "`n### 1. simulacao"
    Conferir ((Rodar "virada-beijo.ps1" @{ Config = $cfg; Simular = $true }) -eq 0) "simulacao termina sem erro"
    Conferir ((Sql $banco "select max(version::int) from flyway_schema_history") -eq "47" -and (Get-FileHash "$raiz\backend\erp-manager.jar").Hash -eq $jarOriginal) "simulacao nao altera banco nem jar"

    Write-Host "`n### 2. falha antes de alterar o banco (outra conexao aberta)"
    $preso = Start-Process "$PgBin\psql.exe" -ArgumentList "-X -w -h localhost -U postgres -d $banco -c `"select pg_sleep(60)`"" -WindowStyle Hidden -PassThru
    Start-Sleep 2
    Conferir ((Rodar "virada-beijo.ps1" @{ Config = $cfg; Confirmado = $true }) -ne 0) "virada recusada"
    Stop-Process -Id $preso.Id -Force -ErrorAction SilentlyContinue
    Start-Sleep 25
    Conferir ((Sql $banco "select max(version::int) from flyway_schema_history") -eq "47" -and (Get-Content -Raw "$env:NSSM_FALSO_DIR\erp-backend.json" | ConvertFrom-Json).Pid -gt 0) "banco intacto e backend antigo religado"

    Write-Host "`n### 3. virada"
    Sql "postgres" "select pg_terminate_backend(pid) from pg_stat_activity where datname='$banco' and query like '%pg_sleep%'" | Out-Null
    Conferir ((Rodar "virada-beijo.ps1" @{ Config = $cfg; Confirmado = $true }) -eq 0) "virada concluida"
    Conferir ((Sql $banco "select max(version::int) from flyway_schema_history") -eq "106") "banco em V106"
    Conferir ((Status "http://127.0.0.1:$PortaSite/login") -eq 200) "tela de login"
    $publico = Invoke-RestMethod "http://127.0.0.1:$PortaSite/backend/configuracao-empresa"
    Conferir (($publico | ConvertTo-Json -Depth 6) -match "Beijo") "site alcanca o backend, com a marca Beijo"
    Conferir ((Get-Content -Raw "$env:NSSM_FALSO_DIR\erp-backend.json") -match "prod,beijo" -and (Get-Content -Raw "$env:NSSM_FALSO_DIR\erp-frontend.json") -match "server.js") "servicos reconfigurados"
    Conferir (-not ((Get-Content -Raw "$env:NSSM_FALSO_DIR\erp-backend.json") -match [regex]::Escape($env:PGPASSWORD) -and (Get-Content -Raw "$env:NSSM_FALSO_DIR\erp-backend.json") -match "PASSWORD")) "nenhum segredo no servico"
    $guarda = (Get-ChildItem "$raiz\backup" -Directory -Filter "virada-*" | Sort-Object Name | Select-Object -Last 1).FullName

    Write-Host "`n### 4. atualizacao normal"
    Conferir ((Rodar "atualizar-sistema.ps1" @{ Alvo = "ambos"; Config = $cfg }) -eq 0) "atualizacao de backend e frontend"
    Conferir ((Status "http://127.0.0.1:$PortaSite/backend/configuracao-empresa") -eq 200) "sistema no ar depois de atualizar"

    Write-Host "`n### 5. jar que nao sobe volta ao anterior"
    $ruins = Join-Path $Trabalho "ruins"; New-Item -ItemType Directory -Force "$ruins\j\BOOT-INF\classes\db\migration", "$ruins\j\BOOT-INF\classes\reports\acertojoia" | Out-Null
    foreach ($f in "db\migration\V106__permissao-pedido-visualizar.sql", "application-beijo.properties", "reports\acertojoia\relAcertoConsigSemiJoias.jasper") { "x" | Set-Content "$ruins\j\BOOT-INF\classes\$f" }
    $b = New-Object byte[] (11MB); (New-Object Random 1).NextBytes($b); [IO.File]::WriteAllBytes("$ruins\j\enchimento.bin", $b)
    if (Test-Path "$ruins\erp-manager.jar") { Remove-Item "$ruins\erp-manager.jar" }
    Push-Location "$ruins\j"; & "$env:SystemRoot\System32\tar.exe" -a -c -f "..\pacote.zip" *; Pop-Location
    Move-Item "$ruins\pacote.zip" "$ruins\erp-manager.jar" -Force
    $antes = (Get-FileHash "$raiz\backend\erp-manager.jar").Hash
    $env:PACOTES_ENSAIO = $ruins
    Conferir ((Rodar "atualizar-backend.ps1" @{}) -ne 0) "atualizacao revertida"
    $env:PACOTES_ENSAIO = $Pacotes
    Start-Sleep 25
    Conferir ((Get-FileHash "$raiz\backend\erp-manager.jar").Hash -eq $antes -and (Status "http://127.0.0.1:$PortaSite/backend/configuracao-empresa") -eq 200) "jar anterior de volta e no ar"

    Write-Host "`n### 5b. jar que fica de pe mas nao responde"
    $mudo = Join-Path $Trabalho "mudo"; New-Item -ItemType Directory -Force "$mudo\classes" | Out-Null
    "public class Mudo { public static void main(String[] a) throws Exception { Thread.sleep(Long.MAX_VALUE); } }" | Set-Content "$mudo\Mudo.java" -Encoding ASCII
    $b = New-Object byte[] (11MB); (New-Object Random 2).NextBytes($b); [IO.File]::WriteAllBytes("$mudo\classes\enchimento.bin", $b)
    $ErrorActionPreference = "Continue"; $propriedadesJava = & java.exe -XshowSettings:properties -version 2>&1; $ErrorActionPreference = "Stop"
    $jdk = Join-Path ((@($propriedadesJava) -match "java\.home")[0] -split "=", 2)[1].Trim() "bin"
    & "$jdk\javac.exe" -d "$mudo\classes" "$mudo\Mudo.java"
    & "$jdk\jar.exe" --create --file "$mudo\erp-manager.jar" --main-class Mudo -C "$mudo\classes" .
    $env:PACOTES_ENSAIO = $mudo
    Conferir ((Rodar "atualizar-backend.ps1" @{ TimeoutSubidaSegundos = 40 }) -ne 0) "atualizacao revertida por falta de resposta"
    $env:PACOTES_ENSAIO = $Pacotes
    Start-Sleep 25
    Conferir ((Get-FileHash "$raiz\backend\erp-manager.jar").Hash -eq $antes -and (Status "http://127.0.0.1:$PortaSite/backend/configuracao-empresa") -eq 200) "jar anterior de volta e no ar"

    Write-Host "`n### 6a. plano de volta com backup truncado (falha depois de criar o banco), duas vezes"
    $estadoJson = Get-Content -Raw "$guarda\estado.json" | ConvertFrom-Json
    $backup = $estadoJson.Backup
    Copy-Item $backup "$backup.inteiro"
    $bytes = [IO.File]::ReadAllBytes($backup)
    $corte = New-Object byte[] ([int]($bytes.Length * 0.6)); [Array]::Copy($bytes, $corte, $corte.Length)
    [IO.File]::WriteAllBytes($backup, $corte)
    $jarNovo = (Get-FileHash "$raiz\backend\erp-manager.jar").Hash
    foreach ($vez in 1, 2) {
        Conferir ((Rodar "voltar-virada.ps1" @{ Config = $cfg; Estado = $guarda; Confirmado = $true }) -ne 0) "volta recusada (tentativa $vez)"
        $servico = Get-Content -Raw "$env:NSSM_FALSO_DIR\erp-backend.json" | ConvertFrom-Json
        Conferir ((Sql $banco "select max(version::int) from flyway_schema_history") -eq "106" -and (Get-FileHash "$raiz\backend\erp-manager.jar").Hash -eq $jarNovo -and $servico.Pid -eq 0) "banco intacto, jar nao trocado e backend antigo nao religado"
        Start-Sleep 1
    }
    Move-Item "$backup.inteiro" $backup -Force
    New-Item -ItemType Directory -Force "$guarda\storage" | Out-Null
    "xml" | Set-Content "$guarda\storage\consulta.xml"

    Write-Host "`n### 6. plano de volta"
    Conferir ((Rodar "voltar-virada.ps1" @{ Config = $cfg; Estado = $guarda; Confirmado = $true }) -eq 0) "volta concluida"
    Start-Sleep 20
    Conferir ((Sql $banco "select max(version::int) from flyway_schema_history") -eq "47") "banco de volta a V47"
    Conferir ((Get-FileHash "$raiz\backend\erp-manager.jar").Hash -eq $jarOriginal) "jar antigo"
    Conferir (Test-Path "$raiz\backend\storage\consulta.xml") "pasta storage devolvida"

    Write-Host "`n### 7. repeticoes do plano de volta"
    Conferir ((Rodar "voltar-virada.ps1" @{ Config = $cfg; Estado = $guarda; Confirmado = $true }) -eq 0 -and (Sql $banco "select max(version::int) from flyway_schema_history") -eq "47") "repetir depois do sucesso nao restaura de novo"
    Parar-Tudo
    # simula a queda entre as duas trocas de nome
    $estadoJson = Get-Content -Raw "$guarda\estado.json" | ConvertFrom-Json
    Start-Sleep 3
    Sql "postgres" "alter database $banco rename to $($estadoJson.Volta.Provisorio)"
    $estadoJson.Volta.Etapa = "trocando"
    $estadoJson | ConvertTo-Json -Depth 5 | Set-Content "$guarda\estado.json" -Encoding UTF8
    Conferir ((Rodar "voltar-virada.ps1" @{ Config = $cfg; Estado = $guarda; Confirmado = $true }) -eq 0 -and (Sql $banco "select max(version::int) from flyway_schema_history") -eq "47") "troca de nomes interrompida e completada"

    # comandos do plano de volta para o site, a partir da copia guardada
    $antigo = Get-Content -Raw "$raiz\backup\frontend-antigo.json" | ConvertFrom-Json
    foreach ($n in "Application", "AppDirectory", "AppParameters") { & "$PSScriptRoot\nssm-falso.ps1" set erp-frontend $n (@($antigo.$n) -join " ") }
    & "$PSScriptRoot\nssm-falso.ps1" reset erp-frontend AppEnvironmentExtra
    & "$PSScriptRoot\nssm-falso.ps1" start erp-frontend
    Start-Sleep 3
    Conferir ((Status "http://127.0.0.1:$PortaSite/") -eq 200) "site antigo de volta"
    Write-Host "`nENSAIO COMPLETO: OK" -ForegroundColor Green
} finally {
    Parar-Tudo
    Start-Sleep 3
    Apagar-Bancos
}
