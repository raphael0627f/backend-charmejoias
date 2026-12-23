<#
Ajusta o endereco do backend gravado no pacote pronto do frontend. O pacote publicado pelo GitHub aponta para
http://localhost:8081 (o da Charme); o backend da Beijo responde em 8080. Pode ser executado mais de uma vez.
    .\ajustar-frontend.ps1 -AppDir C:\ERP\frontend\build
#>
param(
    [string]$AppDir = "C:\ERP\frontend\build",
    [string]$BackendUrl = "http://localhost:8080"
)
$ErrorActionPreference = "Stop"
$manifesto = Join-Path $AppDir ".next\routes-manifest.json"
if (-not (Test-Path $manifesto)) { throw "Pacote do frontend nao encontrado em $AppDir." }
if ((Get-Content -Raw -LiteralPath $manifesto) -notmatch '"destination":\s*"(https?://[^/"]+)/:path\*"') {
    throw "Nao encontrei o endereco do backend no pacote do frontend."
}
$gravado = $Matches[1]
if ($gravado -ne $BackendUrl) {
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    foreach ($nome in @("server.js", ".next\routes-manifest.json", ".next\required-server-files.json")) {
        $arquivo = Join-Path $AppDir $nome
        if (-not (Test-Path $arquivo)) { continue }
        $texto = [System.IO.File]::ReadAllText($arquivo)
        [System.IO.File]::WriteAllText($arquivo, $texto.Replace($gravado, $BackendUrl), $utf8)
    }
    if ((Get-Content -Raw -LiteralPath $manifesto).Contains($gravado)) { throw "Nao consegui trocar o endereco do backend no frontend." }
}
Write-Host "Frontend aponta para o backend em $BackendUrl."
