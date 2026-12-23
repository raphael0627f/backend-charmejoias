<#
VIRADA da Beijo para o sistema unificado (executar UMA unica vez, PowerShell como Administrador):
    .\virada-beijo.ps1 -Simular   faz todas as verificacoes e baixa os pacotes; nao para nem altera nada
    .\virada-beijo.ps1            executa a virada (pede confirmacao)
Se algo falhar antes de o banco ser alterado, os servicos antigos sao religados. Se falhar depois, o script para e informa o
comando de volta (voltar-virada.ps1).
#>
param(
    [string]$Config = "$PSScriptRoot\configuracao.ps1",
    [switch]$Simular,
    [switch]$Confirmado
)
. "$PSScriptRoot\comum.ps1"

$fase = "verificacoes"
$guarda = $null
$c = $null

try {
    $c = Read-Configuracao $Config
    Initialize-Banco $c

    Write-Passo "Verificacoes (nada e alterado)"
    $ponte = Join-Path $PSScriptRoot "..\ponte-beijo"
    if (-not (Test-Path (Join-Path $ponte "ponte-beijo.sql"))) { $ponte = $PSScriptRoot }
    $sqlPonte = Join-Path $ponte "ponte-beijo.sql"
    $sqlConferencia = Join-Path $ponte "conferencia.sql"
    foreach ($arquivo in @($sqlPonte, $sqlConferencia, $c.Jar, $c.Propriedades)) {
        if (-not (Test-Path $arquivo)) { throw "Arquivo nao encontrado: $arquivo" }
    }
    foreach ($imagem in @("cabecalhoSemiJoias.png", "cabecalhoSexShop.png", "rodapeSemiJoias.png", "rodapeSexShop.png")) {
        if (-not (Test-Path (Join-Path $c.PastaRelatorio $imagem))) { throw "Falta a imagem $imagem em $($c.PastaRelatorio)." }
    }

    $antigoBackend = @{}
    foreach ($nome in @("Application", "AppDirectory", "AppParameters", "AppEnvironmentExtra")) { $antigoBackend[$nome] = @(Get-ValorServico $c $c.ServicoBackend $nome) }
    $parametros = $antigoBackend.AppParameters -join " "
    if ($parametros -notmatch "-jar\s.*erp-manager\.jar") { throw "O servico $($c.ServicoBackend) nao esta no formato esperado (java -jar erp-manager.jar). Faca a preparacao do backend descrita no LEIA-ME." }
    if ($parametros -match "beijo") { throw "O servico ja usa o perfil beijo: a virada parece ja ter sido feita." }
    if (($antigoBackend.AppDirectory -join "").TrimEnd("\") -ne $c.PastaBackend) {
        throw "O servico do backend nao trabalha em $($c.PastaBackend); o application-prod.properties deixaria de ser lido."
    }

    $java = $antigoBackend.Application -join ""
    $anterior = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    $versaoJava = (& $java -version 2>&1) -join " "
    $ErrorActionPreference = $anterior
    if ($versaoJava -notmatch 'version "(\d+)' -or [int]$Matches[1] -lt 21) { throw "O Java do servico precisa ser 21 ou superior." }

    $node = (Get-Command node.exe -ErrorAction SilentlyContinue).Source
    if (-not $node) { throw "Node.js nao encontrado. Instale o Node 20.19 (LTS)." }
    if ([version]((& $node --version).TrimStart("v")) -lt [version]"20.9.0") { throw "O Node.js precisa ser 20.9 ou superior." }
    $porta = $c.PortaFrontend

    # o servico do site e preparado a mao, uma vez, como na Charme (LEIA-ME): aqui so se confere
    $pacote = Join-Path $c.PastaFrontend "server.js"
    $manifesto = Join-Path $c.PastaFrontend ".next\routes-manifest.json"
    if (-not (Test-Path $pacote) -or -not (Test-Path (Join-Path $c.PastaFrontend ".next\static"))) {
        throw "Falta o pacote do frontend em $($c.PastaFrontend). Faca a preparacao do LEIA-ME."
    }
    if (-not (Get-Content -Raw -LiteralPath $manifesto).Contains("$($c.UrlBackend)/:path*")) {
        throw "O pacote do frontend nao aponta para $($c.UrlBackend). Rode .\ajustar-frontend.ps1."
    }
    $servicoSite = @{
        AppDirectory = (Get-ValorServico $c $c.ServicoFrontend "AppDirectory") -join ""
        AppParameters = (Get-ValorServico $c $c.ServicoFrontend "AppParameters") -join " "
        Ambiente = @(Get-ValorServico $c $c.ServicoFrontend "AppEnvironmentExtra")
    }
    if ($servicoSite.AppDirectory.TrimEnd("\") -ne $c.PastaFrontend -or $servicoSite.AppParameters.Trim() -ne "server.js" -or $servicoSite.Ambiente -notcontains "PORT=$porta") {
        $pendencia = "O servico $($c.ServicoFrontend) ainda nao foi preparado (node server.js em $($c.PastaFrontend), PORT=$porta). Faca a preparacao do LEIA-ME."
        # a simulacao pode ser feita dias antes, com o site antigo ainda no ar
        if ($Simular) { Write-Host "Pendente para o dia da virada: $pendencia" -ForegroundColor Yellow } else { throw $pendencia }
    }
    if (-not (Test-Path $c.FrontendAntigo)) {
        $pendencia = "Falta $($c.FrontendAntigo), a copia da configuracao antiga do site (passo de preparacao do LEIA-ME)."
        if ($Simular) { Write-Host "Pendente para o dia da virada: $pendencia" -ForegroundColor Yellow } else { throw $pendencia }
    }

    $versaoBanco = "$(Invoke-Sql $c $c.Banco.Nome 'select max(version::int) from flyway_schema_history where success')".Trim()
    if ($versaoBanco -ne "47") { throw "O banco esta na versao $versaoBanco; a virada exige a versao 47 da Beijo." }
    if ("$(Invoke-Sql $c $c.Banco.Nome 'select count(*) from pedidos')".Trim() -ne "0") { throw "Ha pedidos cadastrados: a ponte nao foi ensaiada nessa situacao." }
    $disco = Get-PSDrive -Name (Split-Path $c.PastaBackups -Qualifier).TrimEnd(":")
    if ($disco.Free -lt 2GB) { throw "Menos de 2 GB livres no disco dos backups." }
    Write-Host "Banco $($c.Banco.Nome) em V47; Java e Node adequados; site na porta $porta; backend na porta $($c.PortaBackend)."

    Write-Passo "Baixando e conferindo o backend (antes de parar o sistema)"
    $jar = Get-Pacote $c $c.RepoBackend "erp-manager.jar"
    Test-Jar $jar
    if ($Simular) {
        Write-Host ""
        Write-Host "Simulacao concluida: tudo pronto para a virada. Nada foi alterado." -ForegroundColor Green
        return
    }
    if (-not $Confirmado) {
        Write-Host ""
        if ((Read-Host "O sistema ficara parado. Digite VIRAR para continuar") -cne "VIRAR") { Write-Host "Cancelado."; return }
    }

    $momento = Get-Date -Format "yyyyMMdd-HHmmss"
    $guarda = Join-Path $c.PastaGuarda "virada-$momento"
    New-Item -ItemType Directory -Force -Path $guarda | Out-Null
    Copy-Item $c.Jar (Join-Path $guarda "erp-manager.jar")
    Copy-Item $c.Propriedades (Join-Path $guarda "application-prod.properties")
    $arquivoBackup = Join-Path $c.PastaBackups "antes-virada-$momento.backup"
    $estado = @{ Banco = $c.Banco.Nome; Backup = $arquivoBackup; Backend = $antigoBackend; PortaFrontend = $porta; Ponte = "nao-iniciada" }
    Save-Estado $estado $guarda

    foreach ($servico in @($c.ServicoBackend, $c.ServicoFrontend)) {
        (Invoke-Nssm $c @("dump", $servico)).Texto | Set-Content -LiteralPath (Join-Path $guarda "nssm-$servico.txt") -Encoding UTF8
    }

    Write-Passo "Parando os servicos"
    $fase = "antes-da-ponte"
    Stop-Servico $c $c.ServicoFrontend $porta
    Stop-Servico $c $c.ServicoBackend $c.PortaBackend

    # XMLs de consultas do SPC e outros arquivos gravados pelo backend
    $armazenados = Join-Path $c.PastaBackend "storage"
    if (Test-Path $armazenados) { Copy-Item $armazenados (Join-Path $guarda "storage") -Recurse }

    Write-Passo "Backup do banco"
    Backup-Banco $c $arquivoBackup

    Write-Passo "Conferencia antes da ponte"
    Invoke-Pg $c "psql" @("-X", "-q", "-At", "-v", "ON_ERROR_STOP=1", "-d", $c.Banco.Nome, "-f", $sqlConferencia, "-o", (Join-Path $guarda "antes.txt")) | Out-Null

    Write-Passo "Ponte do banco (V47 para V106)"
    $estado.Ponte = "iniciada"
    Save-Estado $estado $guarda
    $saidaPonte = Invoke-Pg $c "psql" @("-X", "-v", "ON_ERROR_STOP=1", "-d", $c.Banco.Nome, "-f", $sqlPonte)
    $fase = "depois-da-ponte"
    $estado.Ponte = "concluida"
    Save-Estado $estado $guarda
    $saidaPonte | Out-File (Join-Path $guarda "ponte.log")

    Write-Passo "Conferencia depois da ponte"
    Invoke-Pg $c "psql" @("-X", "-q", "-At", "-v", "ON_ERROR_STOP=1", "-d", $c.Banco.Nome, "-f", $sqlConferencia, "-o", (Join-Path $guarda "depois.txt")) | Out-Null
    if (Compare-Object (Get-Content (Join-Path $guarda "antes.txt")) (Get-Content (Join-Path $guarda "depois.txt"))) {
        throw "A conferencia encontrou diferenca nos dados antigos."
    }
    Write-Host "Dados antigos identicos."

    Write-Passo "Instalando o sistema novo"
    Copy-Item $jar $c.Jar -Force

    # fonte Comic Sans da etiqueta Lingerie, copiada do proprio Windows
    New-Item -ItemType Directory -Force -Path $c.PastaFontes | Out-Null
    foreach ($fonte in @("comic.ttf", "comicbd.ttf", "comici.ttf", "comicz.ttf")) {
        $origem = Join-Path $env:SystemRoot "Fonts\$fonte"
        if (-not (Test-Path (Join-Path $c.PastaFontes $fonte))) {
            if (Test-Path $origem) { Copy-Item $origem $c.PastaFontes }
            else { Write-Host "Aviso: fonte $fonte nao encontrada; a etiqueta Lingerie nao sera gerada sem ela." -ForegroundColor Yellow }
        }
    }

    $perfil = "--spring.profiles.active=$($c.Perfil)"
    if ($parametros -match '--spring\.profiles\.active=\S+') { $novosParametros = $parametros -replace '--spring\.profiles\.active=[^\s"]+', $perfil }
    else { $novosParametros = "$parametros $perfil" }
    Set-ValorServico $c $c.ServicoBackend "AppParameters" @($novosParametros)

    # pastas do servidor (nenhum segredo vai para o servico)
    $variaveis = [ordered]@{ LOGO_RELATORIO_PATH = $c.PastaRelatorio; NFE_XML_DIR = $c.PastaNfe; FONTES_PATH = $c.PastaFontes }
    $ambiente = @($antigoBackend.AppEnvironmentExtra | Where-Object { $variaveis.Keys -notcontains ($_ -split "=")[0] })
    foreach ($nome in $variaveis.Keys) { $ambiente += "$nome=$($variaveis[$nome])" }
    Set-ValorServico $c $c.ServicoBackend "AppEnvironmentExtra" $ambiente

    # o nssm recebe texto pela linha de comando: confere se gravou exatamente o pedido
    if (((Get-ValorServico $c $c.ServicoBackend "AppParameters") -join " ") -ne $novosParametros) {
        throw "O servico do backend nao gravou os parametros como esperado. Corrija com: nssm edit $($c.ServicoBackend)"
    }

    Write-Passo "Subindo o backend"
    Start-Servico $c $c.ServicoBackend
    if (-not (Wait-Http $c $c.ServicoBackend "http://127.0.0.1:$($c.PortaBackend)/configuracao-empresa")) { throw "O backend nao respondeu. Veja o log do servico." }
    $versaoBanco = "$(Invoke-Sql $c $c.Banco.Nome 'select max(version::int) from flyway_schema_history where success')".Trim()
    if ([int]$versaoBanco -lt 106) { throw "O banco ficou na versao $versaoBanco." }

    Write-Passo "Atualizando e subindo o site (mesmo script das atualizacoes normais)"
    $global:LASTEXITCODE = 0
    & (Join-Path $PSScriptRoot "atualizar-frontend.ps1") -NssmPath $c.Nssm -ServiceName $c.ServicoFrontend -AppDir $c.PastaFrontend -Porta $porta -BackendUrl $c.UrlBackend
    if ($LASTEXITCODE -ne 0) { Write-Host "Aviso: o pacote mais recente nao foi instalado; segue o pacote preparado." -ForegroundColor Yellow; Start-Servico $c $c.ServicoFrontend }
    if (-not (Wait-Http $c $c.ServicoFrontend "http://127.0.0.1:$porta/login")) { throw "A tela de login nao respondeu." }
    if (-not (Wait-Http $c $c.ServicoFrontend "http://127.0.0.1:$porta/backend/configuracao-empresa")) { throw "O site nao alcanca o backend." }

    Write-Host ""
    Write-Host "VIRADA CONCLUIDA. Banco na versao $versaoBanco." -ForegroundColor Green
    Write-Host "Faca agora os testes do LEIA-ME (entrar, trocar a senha do admin, imprimir). Para voltar: .\voltar-virada.ps1 -Estado `"$guarda`""
} catch {
    Write-Host ""
    Write-Host "ERRO ($fase): $($_.Exception.Message)" -ForegroundColor Red
    # o erro pode ter ocorrido depois do COMMIT: quem decide e o banco, nao o ponto em que o script parou
    if ($fase -eq "antes-da-ponte") {
        try { if (Test-BancoPonteado $c $c.Banco.Nome) { $fase = "depois-da-ponte" } }
        catch { $fase = "desconhecida" }
    }
    if ($fase -eq "desconhecida") {
        Write-Host "Nao consegui consultar o banco: NAO religue o sistema. Com o PostgreSQL no ar, execute:" -ForegroundColor Red
        Write-Host "    .\voltar-virada.ps1 -Estado `"$guarda`"" -ForegroundColor Red
    } elseif ($fase -eq "antes-da-ponte") {
        Write-Host "O banco NAO foi alterado. Religando o sistema antigo..." -ForegroundColor Yellow
        Start-Servico $c $c.ServicoBackend
        Write-Host "O servico do site ja esta no formato novo: restaure a configuracao antiga dele (LEIA-ME, plano de volta)." -ForegroundColor Yellow
    } elseif ($fase -eq "depois-da-ponte") {
        Write-Host "O banco JA FOI alterado. NAO religue o sistema antigo sobre ele. Para voltar ao estado anterior:" -ForegroundColor Red
        Write-Host "    .\voltar-virada.ps1 -Estado `"$guarda`"" -ForegroundColor Red
    } else {
        Write-Host "Este script nao alterou nada."
        $siteParado = $false
        try { $siteParado = -not $Simular -and -not (Test-ServicoRodando $c $c.ServicoFrontend) } catch { }
        if ($siteParado) {
            Write-Host "ATENCAO: o servico do site esta PARADO (preparacao do dia da virada). Para voltar a usar o sistema antigo, devolva a configuracao antiga do site: LEIA-ME, secao Plano de volta." -ForegroundColor Yellow
        }
    }
    exit 1
} finally {
    Clear-Senha $c
}
