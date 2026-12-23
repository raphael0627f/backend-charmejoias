<#
PLANO DE VOLTA: devolve o banco (do backup feito na virada), o jar e o servico do backend ao estado anterior. O servico do site,
preparado a mao, e devolvido a mao: o script mostra os comandos.
O banco ponteado nao e apagado: fica renomeado. Tudo o que foi lancado no sistema novo NAO volta.
    .\voltar-virada.ps1 -Estado "C:\ERP\backup\virada-AAAAMMDD-HHMMSS"
#>
param(
    [Parameter(Mandatory = $true)][string]$Estado,
    [string]$Config = "$PSScriptRoot\configuracao.ps1",
    [switch]$Confirmado
)
. "$PSScriptRoot\comum.ps1"

try {
    $c = Read-Configuracao $Config
    Initialize-Banco $c
    $e = Get-Content -Raw -LiteralPath (Join-Path $Estado "estado.json") | ConvertFrom-Json
    $jarAntigo = Join-Path $Estado "erp-manager.jar"
    if (-not (Test-Path $jarAntigo)) { throw "Falta o jar anterior em $Estado." }
    if ($e.Banco -ne $c.Banco.Nome) { throw "O estado salvo e do banco $($e.Banco), e a configuracao aponta para $($c.Banco.Nome)." }
    if (-not $Confirmado) {
        if ((Read-Host "Voltar ao sistema antigo. Lancamentos feitos no sistema novo serao deixados de fora. Digite VOLTAR") -cne "VOLTAR") { Write-Host "Cancelado."; return }
    }

    Write-Passo "Parando os servicos"
    Stop-Servico $c $c.ServicoFrontend $e.PortaFrontend
    Stop-Servico $c $c.ServicoBackend $c.PortaBackend

    $ponteado = "$(Invoke-Sql $c $c.Banco.Nome "select to_regclass('flyway_schema_history_beijo_v47') is not null")".Trim()
    if ($ponteado -eq "t") {
        Write-Passo "Restaurando o banco"
        if (-not (Test-Path $e.Backup)) { throw "Backup nao encontrado: $($e.Backup)" }
        Invoke-Pg $c "pg_restore" @("-l", $e.Backup) | Out-Null
        $nome = $c.Banco.Nome
        $guardado = "${nome}_ponteado_$(Get-Date -Format 'yyyyMMdd_HHmmss')"
        $local = "$(Invoke-Sql $c 'postgres' "select datcollate || '|' || datctype from pg_database where datname = '$nome'")".Trim().Split("|")
        Invoke-Sql $c "postgres" "alter database $nome rename to $guardado" | Out-Null
        Invoke-Sql $c "postgres" "create database $nome template template0 encoding 'UTF8' lc_collate '$($local[0])' lc_ctype '$($local[1])'" | Out-Null
        Invoke-Pg $c "pg_restore" @("-d", $nome, "--exit-on-error", $e.Backup) | Out-Null
        Write-Host "Banco restaurado. O ponteado ficou como $guardado."
    } else {
        Write-Host "O banco nao foi ponteado: nada a restaurar."
    }

    Write-Passo "Restaurando o jar e os servicos"
    Copy-Item $jarAntigo $c.Jar -Force
    foreach ($nome in @("AppParameters", "AppEnvironmentExtra")) { Set-ValorServico $c $c.ServicoBackend $nome @($e.Backend.$nome) }

    Start-Servico $c $c.ServicoBackend
    Write-Host ""
    Write-Host "Banco e backend restaurados." -ForegroundColor Green
    Write-Host "Agora devolva o servico do site ao modo antigo, neste PowerShell:" -ForegroundColor Yellow
    if (Test-Path $c.FrontendAntigo) {
        $antigo = Get-Content -Raw -LiteralPath $c.FrontendAntigo | ConvertFrom-Json
        foreach ($nome in @("Application", "AppDirectory", "AppParameters")) {
            Write-Host "    nssm set $($c.ServicoFrontend) $nome `"$(@($antigo.$nome) -join ' ')`""
        }
        if (@($antigo.AppEnvironmentExtra | Where-Object { $_ }).Count) { Write-Host "    nssm edit $($c.ServicoFrontend)   (aba Environment: $(@($antigo.AppEnvironmentExtra) -join ' ; '))" }
        else { Write-Host "    nssm reset $($c.ServicoFrontend) AppEnvironmentExtra" }
    } else {
        Write-Host "    use os valores anotados na preparacao (LEIA-ME)."
    }
    Write-Host "    nssm start $($c.ServicoFrontend)"
} catch {
    Write-Host ""
    Write-Host "ERRO: $($_.Exception.Message)" -ForegroundColor Red
    Write-Host "Nao apague nada. O backup da virada e o banco renomeado continuam disponiveis." -ForegroundColor Red
    exit 1
}
