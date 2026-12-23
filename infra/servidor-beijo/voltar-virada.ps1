<#
PLANO DE VOLTA: devolve o banco (do backup feito na virada), o jar e o servico do backend ao estado anterior. O servico do site,
preparado a mao, e devolvido a mao: o script mostra os comandos.
O backup e restaurado num banco provisorio; os nomes so sao trocados depois de a restauracao terminar bem. O banco ponteado
nao e apagado: fica renomeado. Tudo o que foi lancado no sistema novo NAO volta.
Pode ser executado de novo apos uma falha: o andamento fica em estado.json, na pasta de guarda.
    .\voltar-virada.ps1 -Estado "C:\ERP\backup\virada-AAAAMMDD-HHMMSS"
#>
param(
    [Parameter(Mandatory = $true)][string]$Estado,
    [string]$Config = "$PSScriptRoot\configuracao.ps1",
    [switch]$Confirmado
)
. "$PSScriptRoot\comum.ps1"

$c = $null
try {
    $c = Read-Configuracao $Config
    Initialize-Banco $c
    $e = Get-Content -Raw -LiteralPath (Join-Path $Estado "estado.json") | ConvertFrom-Json
    $jarAntigo = Join-Path $Estado "erp-manager.jar"
    if (-not (Test-Path $jarAntigo)) { throw "Falta o jar anterior em $Estado." }
    $nome = $c.Banco.Nome
    if ($e.Banco -ne $nome) { throw "O estado salvo e do banco $($e.Banco), e a configuracao aponta para $nome." }
    if (-not $Confirmado) {
        if ((Read-Host "Voltar ao sistema antigo. Lancamentos feitos no sistema novo serao deixados de fora. Digite VOLTAR") -cne "VOLTAR") { Write-Host "Cancelado."; return }
    }

    Write-Passo "Parando os servicos"
    Stop-Servico $c $c.ServicoFrontend $e.PortaFrontend
    Stop-Servico $c $c.ServicoBackend $c.PortaBackend

    $volta = $e.Volta
    # uma execucao anterior parou entre as duas trocas de nome: completa a troca
    if ($volta -and $volta.Etapa -eq "trocando" -and -not (Test-BancoExiste $c $nome)) {
        Invoke-Sql $c "postgres" "alter database $($volta.Provisorio) rename to $nome" | Out-Null
    }
    if (-not (Test-BancoExiste $c $nome)) { throw "O banco $nome nao existe. Nao religue o sistema; chame o desenvolvedor." }

    if (($volta -and $volta.Etapa -eq "trocando" -and -not (Test-BancoExiste $c $volta.Provisorio)) -or ($volta -and $volta.Etapa -eq "trocado")) {
        Write-Host "O banco ja foi restaurado numa execucao anterior."
    } elseif ($e.Ponte -eq "concluida" -or (Test-BancoPonteado $c $nome)) {
        Write-Passo "Restaurando o backup num banco provisorio"
        if (-not (Test-Path $e.Backup)) { throw "Backup nao encontrado: $($e.Backup)" }
        Invoke-Pg $c "pg_restore" @("-l", $e.Backup) | Out-Null
        $momento = Get-Date -Format "yyyyMMdd_HHmmss"
        $volta = @{ Etapa = "restaurando"; Provisorio = "${nome}_volta_$momento"; Guardado = "${nome}_ponteado_$momento" }
        $e | Add-Member -NotePropertyName Volta -NotePropertyValue $volta -Force
        Save-Estado $e $Estado
        $local = "$(Invoke-Sql $c 'postgres' "select datcollate || '|' || datctype from pg_database where datname = '$nome'")".Trim().Split("|")
        Invoke-Sql $c "postgres" "create database $($volta.Provisorio) template template0 encoding 'UTF8' lc_collate '$($local[0])' lc_ctype '$($local[1])'" | Out-Null
        try {
            Invoke-Pg $c "pg_restore" @("-d", $volta.Provisorio, "--exit-on-error", $e.Backup) | Out-Null
            if (-not (Test-BancoAntigo $c $volta.Provisorio)) { throw "O backup restaurado nao esta em V47." }
        } catch {
            throw "A restauracao falhou e o banco $nome nao foi tocado (o provisorio $($volta.Provisorio) ficou incompleto). $($_.Exception.Message)"
        }

        Write-Passo "Trocando os bancos"
        $volta.Etapa = "trocando"
        Save-Estado $e $Estado
        Invoke-Sql $c "postgres" "alter database $nome rename to $($volta.Guardado)" | Out-Null
        try { Invoke-Sql $c "postgres" "alter database $($volta.Provisorio) rename to $nome" | Out-Null }
        catch { Invoke-Sql $c "postgres" "alter database $($volta.Guardado) rename to $nome" | Out-Null; throw }
        $volta.Etapa = "trocado"
        Save-Estado $e $Estado
        Write-Host "Banco restaurado. O ponteado ficou como $($volta.Guardado)."
    } else {
        Write-Host "O banco nao foi ponteado: nada a restaurar."
    }

    if (-not (Test-BancoAntigo $c $nome)) { throw "O banco $nome nao esta no estado do sistema antigo (V47). O sistema antigo NAO sera religado." }

    Write-Passo "Restaurando o jar e os servicos"
    Copy-Item $jarAntigo $c.Jar -Force
    $armazenados = Join-Path $Estado "storage"
    if (Test-Path $armazenados) {
        $destino = Join-Path $c.PastaBackend "storage"
        New-Item -ItemType Directory -Force -Path $destino | Out-Null
        Get-ChildItem -LiteralPath $armazenados -Force | Copy-Item -Destination $destino -Recurse -Force
    }
    foreach ($parametro in @("AppParameters", "AppEnvironmentExtra")) { Set-ValorServico $c $c.ServicoBackend $parametro @($e.Backend.$parametro) }

    Start-Servico $c $c.ServicoBackend
    if (-not (Wait-Resposta $c $c.ServicoBackend "http://127.0.0.1:$($c.PortaBackend)/")) {
        throw "Banco, jar e servico foram restaurados, mas o backend antigo nao respondeu. Veja o log do servico $($c.ServicoBackend) antes de continuar."
    }
    Write-Host ""
    Write-Host "Banco e backend restaurados; o backend antigo esta respondendo." -ForegroundColor Green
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
    Write-Host "Nao apague nada. Corrija a causa e execute este script de novo, ou chame o desenvolvedor." -ForegroundColor Red
    exit 1
} finally {
    Clear-Senha $c
}
