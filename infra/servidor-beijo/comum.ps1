# Funcoes usadas pelos scripts de atualizacao e de virada do servidor da Beijo. Nao executar diretamente.
# Compativel com o Windows PowerShell 5.1.

$ErrorActionPreference = "Stop"

function Write-Passo($mensagem) {
    Write-Host ""
    Write-Host "==> $mensagem" -ForegroundColor Cyan
}

function Read-Configuracao([string]$Arquivo) {
    $c = & $Arquivo
    if ($c.ExigirAdministrador) {
        $principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
        if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
            throw "Execute o PowerShell como Administrador."
        }
    }
    $raiz = $c.Raiz.TrimEnd("\")
    $c.PastaBackend = Join-Path $raiz "backend"
    $c.Jar = Join-Path $c.PastaBackend "erp-manager.jar"
    $c.Propriedades = Join-Path $c.PastaBackend "application-prod.properties"
    $c.PastaFrontend = Join-Path $raiz "frontend\build"
    $c.PastaBackups = Join-Path $raiz "backups_bd"
    $c.PastaGuarda = Join-Path $raiz "backup"
    $c.PastaDownload = Join-Path $raiz "update\download"
    $c.FrontendAntigo = Join-Path $c.PastaGuarda "frontend-antigo.json"
    if (-not $c.PastaRelatorio) { $c.PastaRelatorio = Join-Path $raiz "relatorio" }
    if (-not $c.PastaNfe) { $c.PastaNfe = Join-Path $raiz "NFe XML" }
    if (-not $c.PastaFontes) { $c.PastaFontes = Join-Path $raiz "fontes" }
    return $c
}

# ---------- application-prod.properties (somente leitura; os valores nunca sao exibidos) ----------

function Read-Propriedades([string]$Arquivo) {
    if (-not (Test-Path $Arquivo)) { throw "Arquivo nao encontrado: $Arquivo" }
    $resultado = @{}
    foreach ($linha in Get-Content -LiteralPath $Arquivo) {
        if ($linha -match '^\s*([^#!\s][^=]*?)\s*=\s*(.*)$') {
            $chave = $Matches[1]
            $valor = $Matches[2].TrimEnd() -replace '\\([\\:=#!])', '$1'
            if ($valor -match '^\$\{([A-Za-z0-9_]+)(?::(.*))?\}$') {
                $nome = $Matches[1]; $padrao = $Matches[2]
                $valor = [Environment]::GetEnvironmentVariable($nome, "Machine")
                if (-not $valor) { $valor = [Environment]::GetEnvironmentVariable($nome) }
                if (-not $valor) { $valor = $padrao }
            }
            $resultado[$chave] = $valor
        }
    }
    return $resultado
}

# nome, host, porta e usuario do banco; a senha vai para PGPASSWORD (so neste processo)
function Initialize-Banco($c) {
    $p = Read-Propriedades $c.Propriedades
    $url = $p["spring.datasource.url"]
    if (-not $url) { $url = "jdbc:postgresql://localhost:5432/manager_erp" }
    if ($url -notmatch '^jdbc:postgresql://([^:/]+)(?::(\d+))?/([^?]+)') { throw "spring.datasource.url em formato inesperado." }
    $banco = @{ Servidor = $Matches[1]; Porta = $Matches[2]; Nome = $Matches[3]; Usuario = $p["spring.datasource.username"] }
    if (-not $banco.Porta) { $banco.Porta = "5432" }
    if (-not $banco.Usuario) { $banco.Usuario = "postgres" }
    if ($p["spring.datasource.password"]) { $env:PGPASSWORD = $p["spring.datasource.password"]; $c.DefiniuSenha = $true }
    if (-not $env:PGPASSWORD) { throw "Nao foi possivel obter a senha do banco. Defina a variavel PGPASSWORD neste PowerShell." }
    $env:PGCLIENTENCODING = "UTF8"
    $c.Banco = $banco
    $c.PortaBackend = 8080
    if ($p["server.port"]) { $c.PortaBackend = [int]$p["server.port"] }
    if (-not $c.UrlBackend) { $c.UrlBackend = "http://localhost:$($c.PortaBackend)" }
}

# a senha nao fica na janela do PowerShell depois do script
function Clear-Senha($c) {
    if ($c -and $c.DefiniuSenha) { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
}

# estado da virada e da volta, na pasta de guarda
function Save-Estado($Estado, [string]$Pasta) {
    $destino = Join-Path $Pasta "estado.json"
    $Estado | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath "$destino.novo" -Encoding UTF8
    Move-Item -LiteralPath "$destino.novo" -Destination $destino -Force
}

# ---------- PostgreSQL ----------

# roda um utilitario do PostgreSQL ja com servidor, porta e usuario; a saida de erro nao interrompe o script
function Invoke-Pg($c, [string]$Programa, [string[]]$Argumentos) {
    $exe = Join-Path $c.PgBin "$Programa.exe"
    if (-not (Test-Path $exe)) { throw "Nao encontrei $exe (ajuste PgBin em configuracao.ps1)." }
    $todos = @("-h", $c.Banco.Servidor, "-p", $c.Banco.Porta, "-U", $c.Banco.Usuario, "-w") + $Argumentos
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try { $saida = & $exe @todos 2>&1; $codigo = $LASTEXITCODE } finally { $ErrorActionPreference = $anterior }
    if ($codigo -ne 0) { throw "$Programa falhou: $(($saida | Select-Object -Last 4) -join ' | ')" }
    return $saida
}

function Invoke-Sql($c, [string]$Banco, [string]$Comando) {
    return Invoke-Pg $c "psql" @("-X", "-q", "-At", "-v", "ON_ERROR_STOP=1", "-d", $Banco, "-c", $Comando)
}

function Test-BancoExiste($c, [string]$Banco) {
    return "$(Invoke-Sql $c 'postgres' "select count(*) from pg_database where datname = '$Banco'")".Trim() -eq "1"
}

# a ponte guarda o historico antigo nesta tabela: se existe, o banco foi ponteado
function Test-BancoPonteado($c, [string]$Banco) {
    return "$(Invoke-Sql $c $Banco "select to_regclass('flyway_schema_history_beijo_v47') is not null")".Trim() -eq "t"
}

# banco em que o sistema antigo pode subir: V47, nao ponteado
function Test-BancoAntigo($c, [string]$Banco) {
    if (Test-BancoPonteado $c $Banco) { return $false }
    return "$(Invoke-Sql $c $Banco 'select max(version::int) from flyway_schema_history where success')".Trim() -eq "47"
}

function Backup-Banco($c, [string]$Destino) {
    New-Item -ItemType Directory -Force -Path (Split-Path $Destino -Parent) | Out-Null
    Invoke-Pg $c "pg_dump" @("-Fc", "-f", $Destino, $c.Banco.Nome) | Out-Null
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try { $lista = & (Join-Path $c.PgBin "pg_restore.exe") -l $Destino 2>&1; $codigo = $LASTEXITCODE } finally { $ErrorActionPreference = $anterior }
    if ($codigo -ne 0 -or @($lista).Count -lt 20 -or (Get-Item $Destino).Length -lt 10KB) { throw "O backup $Destino nao passou na verificacao (pg_restore -l)." }
    Write-Host "Backup verificado: $Destino ($([math]::Round((Get-Item $Destino).Length / 1MB, 1)) MB)"
}

# ---------- servicos NSSM ----------

# o nssm escreve em UTF-16: os caracteres nulos sao removidos
function Invoke-Nssm($c, [string[]]$Argumentos) {
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try { $saida = & $c.Nssm @Argumentos 2>&1; $codigo = $LASTEXITCODE } finally { $ErrorActionPreference = $anterior }
    $linhas = @($saida | ForEach-Object { "$_" -replace "`0", "" } | Where-Object { $_.Trim() })
    return @{ Codigo = $codigo; Linhas = $linhas; Texto = ($linhas -join "`n") }
}

function Get-ValorServico($c, [string]$Servico, [string]$Parametro) {
    $r = Invoke-Nssm $c @("get", $Servico, $Parametro)
    if ($r.Codigo -ne 0) { throw "nssm nao leu $Parametro do servico $Servico (o servico existe?)." }
    return $r.Linhas
}

function Set-ValorServico($c, [string]$Servico, [string]$Parametro, [string[]]$Valores) {
    $validos = @($Valores | Where-Object { $_ })
    if ($validos.Count -eq 0) { $r = Invoke-Nssm $c @("reset", $Servico, $Parametro) }
    else { $r = Invoke-Nssm $c (@("set", $Servico, $Parametro) + $validos) }
    if ($r.Codigo -ne 0) { throw "nssm nao gravou $Parametro no servico $Servico." }
}

function Test-ServicoRodando($c, [string]$Servico) {
    return (Invoke-Nssm $c @("status", $Servico)).Texto -match "SERVICE_RUNNING"
}

function Test-PortaEmUso([int]$Porta) {
    return [bool](Get-NetTCPConnection -State Listen -LocalPort $Porta -ErrorAction SilentlyContinue)
}

function Stop-Servico($c, [string]$Servico, [int]$Porta) {
    Invoke-Nssm $c @("stop", $Servico) | Out-Null
    $limite = (Get-Date).AddSeconds(60)
    while ((Test-ServicoRodando $c $Servico) -or ($Porta -gt 0 -and (Test-PortaEmUso $Porta))) {
        if ((Get-Date) -gt $limite) { throw "O servico $Servico nao parou (porta $Porta)." }
        Start-Sleep -Seconds 2
    }
}

function Start-Servico($c, [string]$Servico) {
    Invoke-Nssm $c @("start", $Servico) | Out-Null
}

# espera o endereco responder 200 e o servico continuar de pe
function Wait-Http($c, [string]$Servico, [string]$Url) {
    $limite = (Get-Date).AddSeconds($c.TimeoutSubidaSegundos)
    while ((Get-Date) -lt $limite) {
        Start-Sleep -Seconds 3
        try {
            if ((Invoke-WebRequest -UseBasicParsing -Uri $Url -TimeoutSec 10).StatusCode -eq 200) {
                Start-Sleep -Seconds 5
                return (Test-ServicoRodando $c $Servico)
            }
        } catch { }
    }
    return $false
}

# o sistema antigo nao tem a rota usada no novo: qualquer resposta HTTP indica que esta de pe
function Wait-Resposta($c, [string]$Servico, [string]$Url) {
    $limite = (Get-Date).AddSeconds($c.TimeoutSubidaSegundos)
    while ((Get-Date) -lt $limite) {
        Start-Sleep -Seconds 3
        $respondeu = $false
        try { Invoke-WebRequest -UseBasicParsing -Uri $Url -TimeoutSec 10 | Out-Null; $respondeu = $true }
        catch [System.Net.WebException] { $respondeu = $null -ne $_.Exception.Response }
        catch { }
        if ($respondeu) { Start-Sleep -Seconds 5; return (Test-ServicoRodando $c $Servico) }
    }
    return $false
}

# ---------- pacotes publicados no GitHub ----------

function Get-Pacote($c, [string]$Repo, [string]$Nome) {
    New-Item -ItemType Directory -Force -Path $c.PastaDownload | Out-Null
    $destino = Join-Path $c.PastaDownload $Nome
    if (Test-Path $destino) { Remove-Item $destino -Force }
    if ($c.PacotesLocais) {
        Copy-Item (Join-Path $c.PacotesLocais $Nome) $destino
        Write-Host "Pacote local: $Nome"
    } else {
        $token = [Environment]::GetEnvironmentVariable("ERP_GITHUB_TOKEN", "Machine")
        if (-not $token) { $token = $env:ERP_GITHUB_TOKEN }
        if (-not $token) { throw "Defina a variavel de ambiente de maquina ERP_GITHUB_TOKEN." }
        $cabecalhos = @("-H", "Authorization: Bearer $token", "-H", "X-GitHub-Api-Version: 2022-11-28")
        $json = & curl.exe -sS -f @cabecalhos -H "Accept: application/vnd.github+json" "https://api.github.com/repos/$Repo/releases/tags/latest"
        if ($LASTEXITCODE -ne 0) { throw "Nao foi possivel consultar a release de $Repo (confira o token e o repositorio)." }
        $release = ($json -join "`n") | ConvertFrom-Json
        $asset = $release.assets | Where-Object { $_.name -eq $Nome } | Select-Object -First 1
        if (-not $asset) { throw "A release 'latest' de $Repo nao tem o $Nome." }
        Write-Host "Versao: $($release.name) - $($release.body)"
        & curl.exe -sS -f -L @cabecalhos -H "Accept: application/octet-stream" -o $destino "https://api.github.com/repos/$Repo/releases/assets/$($asset.id)"
        if ($LASTEXITCODE -ne 0) { throw "Falha ao baixar o $Nome." }
    }
    if ((Get-Item $destino).Length -lt 5MB) { throw "O arquivo $Nome e pequeno demais para ser valido." }
    return $destino
}

# o jar precisa conter a linha do tempo do banco e os arquivos proprios da Beijo
function Test-Jar([string]$Arquivo) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($Arquivo)
    try { $nomes = @($zip.Entries | ForEach-Object { $_.FullName }) } finally { $zip.Dispose() }
    foreach ($exigido in @(
            "BOOT-INF/classes/db/migration/V106__permissao-pedido-visualizar.sql",
            "BOOT-INF/classes/application-beijo.properties",
            "BOOT-INF/classes/reports/acertojoia/relAcertoConsigSemiJoias.jasper")) {
        if ($nomes -notcontains $exigido) { throw "O jar nao e do sistema unificado com as alteracoes da Beijo (falta $exigido). A release foi publicada?" }
    }
}
