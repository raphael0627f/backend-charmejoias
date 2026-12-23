# Substituto do nssm SO PARA ENSAIO: guarda a configuracao em arquivos JSON (NSSM_FALSO_DIR) e inicia processos reais.
$ErrorActionPreference = "Stop"
$acao, $servico = $args[0], $args[1]
$arquivo = Join-Path $env:NSSM_FALSO_DIR "$servico.json"
if (-not (Test-Path $arquivo)) { Write-Output "servico inexistente"; exit 3 }
$s = Get-Content -Raw $arquivo | ConvertFrom-Json
function Save { $s | ConvertTo-Json -Depth 4 | Set-Content $arquivo -Encoding UTF8 }
$vivo = $s.Pid -and (Get-Process -Id $s.Pid -ErrorAction SilentlyContinue)
switch ($acao) {
    "get"    { $s.($args[2]) | Where-Object { $_ } | ForEach-Object { Write-Output $_ } }
    "set"    { $valores = @($args[3..($args.Count - 1)] | ForEach-Object { $_ -replace '\\"', '"' })
               if ($args[2] -eq "AppEnvironmentExtra") { $s.AppEnvironmentExtra = $valores } else { $s.($args[2]) = $valores -join " " }
               Save }
    "reset"  { $s.($args[2]) = @(); Save }
    "status" { if ($vivo) { Write-Output "SERVICE_RUNNING" } else { Write-Output "SERVICE_STOPPED" } }
    "dump"   { Write-Output ($s | ConvertTo-Json -Depth 4) }
    "start"  {
        if ($vivo) { exit 0 }
        $antes = @{}
        foreach ($linha in @($s.AppEnvironmentExtra | Where-Object { $_ })) { $n, $v = $linha -split "=", 2; $antes[$n] = [Environment]::GetEnvironmentVariable($n); Set-Item "env:$n" $v }
        $log = Join-Path $env:NSSM_FALSO_DIR "$servico-$(Get-Date -Format 'HHmmssfff')"
        $p = Start-Process -FilePath "$($s.Application)" -ArgumentList "$($s.AppParameters)" -WorkingDirectory "$($s.AppDirectory)" -WindowStyle Hidden -PassThru -RedirectStandardOutput "$log.log" -RedirectStandardError "$log.err"
        foreach ($n in $antes.Keys) { [Environment]::SetEnvironmentVariable($n, $antes[$n]) }
        $s.Pid = $p.Id; Save }
    "stop"   { if ($vivo) { & taskkill.exe /F /T /PID $s.Pid | Out-Null; $s.Pid = 0; Save } }
}
exit 0
