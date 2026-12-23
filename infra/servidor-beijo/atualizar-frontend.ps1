#Requires -RunAsAdministrator
<#
Atualiza o frontend em producao SEM codigo-fonte no servidor: baixa o pacote mais recente
(erp-frontend.zip da release "latest" do GitHub, gerada pelo GitHub Actions - Next.js em modo
standalone, ja compilado), troca a pasta da aplicacao e reinicia o servico.
Se o servico nao subir (ou o site nao responder) com a versao nova, volta automaticamente
para a pasta anterior.

Requisitos no servidor:
  - variavel de ambiente de maquina ERP_GITHUB_TOKEN com um token do GitHub (fine-grained,
    com os repositorios do backend e do frontend, permissao "Contents: Read-only")
  - curl.exe e tar.exe (ja vem no Windows 10/11) e nssm
  - servico NSSM configurado para rodar "node server.js" dentro de AppDir (ver docs/deploy-frontend.md)

Uso (PowerShell como Administrador):
    .\atualizar-frontend.ps1
#>

param(
    [string]$Repo = "raphael0627f/frontend-charmejoias",
    [string]$AppDir = "C:\ERP\frontend\build",
    [string]$ServiceName = "erp-frontend",
    [string]$NssmPath = "nssm",
    [int]$Porta = 80,
    # Beijo: o pacote publicado aponta para o backend da Charme (8081); ver ajustar-frontend.ps1
    [string]$BackendUrl = "http://localhost:8080",
    [int]$TimeoutSubidaSegundos = 90,
    [int]$BackupsManter = 3
)

$ErrorActionPreference = "Stop"

function Write-Passo($mensagem) {
    Write-Host ""
    Write-Host "==> $mensagem" -ForegroundColor Cyan
}

$token = [Environment]::GetEnvironmentVariable("ERP_GITHUB_TOKEN", "Machine")
if (-not $token) { $token = $env:ERP_GITHUB_TOKEN }
if (-not $token) {
    Write-Host "Defina a variavel de ambiente ERP_GITHUB_TOKEN (token do GitHub com leitura do repositorio)." -ForegroundColor Red
    exit 1
}

$AppDir = $AppDir.TrimEnd("\")
$pasta = Split-Path $AppDir -Parent
$nomePasta = Split-Path $AppDir -Leaf
$temporario = Join-Path $pasta "erp-frontend.novo.zip"
$pastaNova = "$AppDir.novo"
$tar = Join-Path $env:SystemRoot "System32\tar.exe"
$cabecalhos = @("-H", "Authorization: Bearer $token", "-H", "X-GitHub-Api-Version: 2022-11-28")

# espera o servico ficar Running, o site responder 200 em /login e o servico continuar
# Running logo depois (nao cair em seguida). Devolve $true/$false
function Test-Subiu {
    try {
        $limite = (Get-Date).AddSeconds($TimeoutSubidaSegundos)
        $rodando = $false
        while ((Get-Date) -lt $limite) {
            Start-Sleep -Seconds 3
            if ((Get-Service $ServiceName).Status -eq "Running") { $rodando = $true; break }
        }
        if (-not $rodando) { return $false }

        $respondeu = $false
        while ((Get-Date) -lt $limite) {
            try {
                $resposta = Invoke-WebRequest -UseBasicParsing -Uri "http://127.0.0.1:$Porta/login" -TimeoutSec 10
                if ($resposta.StatusCode -eq 200) { $respondeu = $true; break }
            } catch {
                # ainda subindo: tenta de novo
            }
            Start-Sleep -Seconds 3
        }
        if (-not $respondeu) { return $false }

        Start-Sleep -Seconds 5
        return (Get-Service $ServiceName).Status -eq "Running"
    } catch {
        # servico inexistente ou erro ao consultar: conta como falha de subida (aciona o rollback)
        return $false
    }
}

# renomear pode falhar um instante se o Windows ainda estiver soltando arquivos do processo parado
function Rename-ComRetentativa($origem, $novoNome) {
    for ($i = 1; $i -le 5; $i++) {
        try {
            Rename-Item -LiteralPath $origem -NewName $novoNome
            return
        } catch {
            if ($i -eq 5) { throw }
            Start-Sleep -Seconds 3
        }
    }
}

$backup = $null
$revertendo = $false

try {
    Write-Passo "Consultando a release mais recente em $Repo"
    $json = & curl.exe -sS -f @cabecalhos -H "Accept: application/vnd.github+json" "https://api.github.com/repos/$Repo/releases/tags/latest"
    if ($LASTEXITCODE -ne 0) { throw "Nao foi possivel consultar a release (confira o token, se ele inclui o repositorio do frontend, e o nome do repositorio)" }
    $release = $json | ConvertFrom-Json
    $asset = $release.assets | Where-Object { $_.name -eq "erp-frontend.zip" } | Select-Object -First 1
    if (-not $asset) { throw "A release 'latest' nao tem o erp-frontend.zip (o build do GitHub Actions terminou?)" }
    Write-Host "Versao: $($release.name) - $($release.body)"

    Write-Passo "Baixando o pacote novo"
    & curl.exe -sS -f -L @cabecalhos -H "Accept: application/octet-stream" -o $temporario "https://api.github.com/repos/$Repo/releases/assets/$($asset.id)"
    if ($LASTEXITCODE -ne 0) { throw "Falha ao baixar o pacote" }

    # sanidade: o pacote e um zip ("PK") com alguns MB
    $cabecalho = New-Object byte[] 2
    $arquivo = [System.IO.File]::OpenRead($temporario)
    try { [void]$arquivo.Read($cabecalho, 0, 2); $tamanho = $arquivo.Length } finally { $arquivo.Dispose() }
    if ($tamanho -lt 5MB -or $cabecalho[0] -ne 0x50 -or $cabecalho[1] -ne 0x4B) {
        throw "O arquivo baixado nao parece um pacote valido ($tamanho bytes)"
    }

    Write-Passo "Extraindo o pacote"
    if (Test-Path $pastaNova) { Remove-Item $pastaNova -Recurse -Force }
    New-Item -ItemType Directory -Path $pastaNova | Out-Null
    & $tar -xf $temporario -C $pastaNova
    if ($LASTEXITCODE -ne 0) { throw "Falha ao extrair o pacote" }
    if (-not (Test-Path (Join-Path $pastaNova "server.js")) -or -not (Test-Path (Join-Path $pastaNova ".next\static"))) {
        throw "O pacote extraido nao tem o server.js e o .next\static esperados"
    }
    Remove-Item $temporario -Force
    & (Join-Path $PSScriptRoot "ajustar-frontend.ps1") -AppDir $pastaNova -BackendUrl $BackendUrl

    Write-Passo "Parando o servico $ServiceName"
    & $NssmPath stop $ServiceName | Out-Null

    # troca de pastas: a atual vira backup e a nova assume o lugar
    if (Test-Path $AppDir) {
        $nomeBackup = "$nomePasta.bak-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
        $backup = Join-Path $pasta $nomeBackup
        Rename-ComRetentativa $AppDir $nomeBackup
        Write-Host "Backup da versao anterior: $backup"
    } else {
        Write-Host "Primeira instalacao em $AppDir (nao ha versao anterior para guardar)."
    }
    Move-Item $pastaNova $AppDir

    Write-Passo "Iniciando o servico $ServiceName"
    & $NssmPath start $ServiceName | Out-Null

    Write-Passo "Verificando se o site responde em http://127.0.0.1:$Porta/login"
    if (-not (Test-Subiu)) {
        if (-not $backup) {
            throw "O frontend novo nao subiu e nao ha versao anterior para restaurar. Veja o log do servico $ServiceName"
        }
        Write-Host "O frontend novo nao subiu. Voltando para a versao anterior..." -ForegroundColor Yellow
        $revertendo = $true
        & $NssmPath stop $ServiceName | Out-Null
        # a pasta com problema e preservada (nao apagada) para diagnostico
        $nomeFalhou = "$nomePasta.falhou-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
        Rename-ComRetentativa $AppDir $nomeFalhou
        Rename-ComRetentativa $backup $nomePasta
        $revertendo = $false
        & $NssmPath start $ServiceName | Out-Null
        if (Test-Subiu) {
            throw "Atualizacao revertida: o frontend novo nao iniciou e a versao anterior voltou a responder. Pasta com problema guardada em $pasta\$nomeFalhou. Veja o log do servico $ServiceName"
        }
        throw "Atualizacao revertida, mas a versao anterior TAMBEM NAO respondeu em http://127.0.0.1:$Porta/login. Verifique o servico $ServiceName e o log dele (pasta com problema: $pasta\$nomeFalhou)"
    }

    # guarda so as ultimas N pastas de backup (e de versoes que falharam); o sufixo
    # yyyyMMdd-HHmmss ordena por nome. Falhar aqui e so aviso: a atualizacao ja foi concluida.
    foreach ($padrao in @("$nomePasta.bak-*", "$nomePasta.falhou-*")) {
        try {
            Get-ChildItem -Path $pasta -Directory -Filter $padrao -ErrorAction Stop | Sort-Object Name -Descending | Select-Object -Skip $BackupsManter | Remove-Item -Recurse -Force -ErrorAction Stop
        } catch {
            Write-Host "Aviso: nao foi possivel apagar pastas antigas ($padrao): $($_.Exception.Message)" -ForegroundColor Yellow
        }
    }

    Write-Host ""
    Write-Host "Frontend atualizado com sucesso." -ForegroundColor Green
    # evita que um $LASTEXITCODE herdado de um exe nativo (nssm/curl/tar) marque falha falsa
    $global:LASTEXITCODE = 0
    exit 0
} catch {
    Write-Host ""
    Write-Host "ERRO: $($_.Exception.Message)" -ForegroundColor Red
    if (Test-Path $temporario) { Remove-Item $temporario -Force -ErrorAction SilentlyContinue }
    if (Test-Path $pastaNova) { Remove-Item $pastaNova -Recurse -Force -ErrorAction SilentlyContinue }
    # se a troca de pastas parou no meio (versao anterior ja renomeada), devolve a anterior
    if ($backup -and (Test-Path $backup) -and -not (Test-Path $AppDir)) {
        Rename-Item -LiteralPath $backup -NewName $nomePasta -ErrorAction SilentlyContinue
    }
    if ($revertendo -and (Test-Path $backup)) {
        Write-Host "ATENCAO: nao foi possivel concluir a volta automatica. Restaure a mao: pare o servico $ServiceName, renomeie a pasta $AppDir (versao com problema) e renomeie $backup para $AppDir, depois inicie o servico." -ForegroundColor Red
    }
    # garante que o servico nao fique parado por causa de uma falha no meio do caminho
    if ((Get-Service $ServiceName -ErrorAction SilentlyContinue).Status -ne "Running") {
        & $NssmPath start $ServiceName | Out-Null
    }
    exit 1
}
