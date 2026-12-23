#Requires -RunAsAdministrator
<#
Atualiza o sistema em producao. Voce escolhe o que atualizar:
  - backend : baixa o jar mais recente do GitHub e reinicia o servico (atualizar-backend.ps1)
  - frontend: baixa o pacote mais recente do GitHub e reinicia o servico (atualizar-frontend.ps1)
  - ambos

Uso: clique com botao direito -> "Executar com PowerShell" (como Administrador) e escolha no
menu, ou passe direto no terminal PowerShell ja aberto como Administrador:
    .\atualizar-sistema.ps1                    (mostra o menu)
    .\atualizar-sistema.ps1 -Alvo backend
    .\atualizar-sistema.ps1 -Alvo frontend
    .\atualizar-sistema.ps1 -Alvo ambos
#>

param(
    [ValidateSet("", "backend", "frontend", "ambos")]
    [string]$Alvo = "",
    [string]$NssmPath = "nssm",
    [string]$BackendServiceName = "erp-backend",
    [string]$FrontendServiceName = "erp-frontend",
    # DIFERE do script da Charme: porta do site e endereco do backend vem de configuracao.ps1
    [string]$Config = "$PSScriptRoot\configuracao.ps1"
)

$ErrorActionPreference = "Stop"

function Write-Passo($mensagem) {
    Write-Host ""
    Write-Host "==> $mensagem" -ForegroundColor Cyan
}

function Invoke-Passo($mensagem, [scriptblock]$acao) {
    Write-Passo $mensagem
    & $acao
    if ($LASTEXITCODE -ne $null -and $LASTEXITCODE -ne 0) {
        throw "Falhou: $mensagem (exit code $LASTEXITCODE)"
    }
}

# valida que esta rodando elevado (o #Requires acima ja bloqueia, isso e so uma segunda checagem clara)
$identidadeAtual = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = New-Object Security.Principal.WindowsPrincipal($identidadeAtual)
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host "Este script precisa ser executado como Administrador." -ForegroundColor Red
    exit 1
}

# sem -Alvo: pergunta (duplo-clique no .bat cai aqui)
if (-not $Alvo) {
    Write-Host ""
    Write-Host "O que voce quer atualizar?" -ForegroundColor Cyan
    Write-Host "  1 - Backend"
    Write-Host "  2 - Frontend"
    Write-Host "  3 - Backend e Frontend"
    Write-Host "  0 - Cancelar"
    $escolha = Read-Host "Digite o numero"
    switch ($escolha) {
        "1" { $Alvo = "backend" }
        "2" { $Alvo = "frontend" }
        "3" { $Alvo = "ambos" }
        default {
            Write-Host "Nada foi atualizado." -ForegroundColor Yellow
            exit 0
        }
    }
}

$cfg = & $Config
$portaBackend = 8080
$propriedades = Join-Path $cfg.Raiz "backend\application-prod.properties"
if (Test-Path $propriedades) {
    foreach ($linha in Get-Content -LiteralPath $propriedades) { if ($linha -match '^\s*server\.port\s*=\s*(\d+)') { $portaBackend = [int]$Matches[1] } }
}
$urlBackend = $cfg.UrlBackend
if (-not $urlBackend) { $urlBackend = "http://localhost:$portaBackend" }

$atualizarBackend = $Alvo -in @("backend", "ambos")
$atualizarFrontend = $Alvo -in @("frontend", "ambos")
$erro = $false
$frontendIniciado = $false

try {
    if ($atualizarBackend) {
        Invoke-Passo "Atualizando backend (baixa o jar mais recente e reinicia $BackendServiceName)" {
            $scriptBackend = Join-Path $PSScriptRoot "atualizar-backend.ps1"
            & $scriptBackend -ServiceName $BackendServiceName -NssmPath $NssmPath -PortaBackend $portaBackend
        }
    }

    if ($atualizarFrontend) {
        $frontendIniciado = $true
        Invoke-Passo "Atualizando frontend (baixa o pacote mais recente e reinicia $FrontendServiceName)" {
            $scriptFrontend = Join-Path $PSScriptRoot "atualizar-frontend.ps1"
            & $scriptFrontend -ServiceName $FrontendServiceName -NssmPath $NssmPath -Porta $cfg.PortaFrontend -BackendUrl $urlBackend
        }
    }

    Write-Host ""
    Write-Host "Atualizacao concluida com sucesso ($Alvo)." -ForegroundColor Green
} catch {
    $erro = $true
    Write-Host ""
    Write-Host "ERRO durante a atualizacao: $($_.Exception.Message)" -ForegroundColor Red
    if ($atualizarFrontend -and -not $frontendIniciado) {
        Write-Host "Frontend NAO foi atualizado porque o backend falhou." -ForegroundColor Yellow
    }
}

if ($erro) { exit 1 }
