# Parametros do servidor da Beijo, usados por todos os scripts desta pasta. Ajuste aqui, nunca dentro dos scripts.
# Nao grave senhas nem tokens neste arquivo: a senha do banco e lida do application-prod.properties do servidor
# e o token do GitHub vem da variavel de ambiente de maquina ERP_GITHUB_TOKEN.
@{
    Raiz                 = "C:\ERP"
    ServicoBackend       = "erp-backend"
    ServicoFrontend      = "erp-frontend"
    Nssm                 = "nssm"
    PgBin                = "C:\Program Files\PostgreSQL\18\bin"
    RepoBackend          = "raphael0627f/backend-charmejoias"
    Perfil               = "prod,beijo"

    PortaFrontend        = 80
    # vazio = http://localhost:<server.port do application-prod.properties>
    UrlBackend           = ""

    # vazio = dentro de Raiz (backend, relatorio, "NFe XML", fontes, backups_bd, frontend\build, backup)
    PastaRelatorio       = ""
    PastaNfe             = ""
    PastaFontes          = ""

    # pasta local com o erp-manager.jar, no lugar do download (usada nos ensaios)
    PacotesLocais        = ""
    ExigirAdministrador  = $true
    TimeoutSubidaSegundos = 180
}
