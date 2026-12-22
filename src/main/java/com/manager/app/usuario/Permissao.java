package com.manager.app.usuario;

// conjunto fixo de permissões do sistema - uma por ação de escrita/sensível de cada módulo.
// Leitura (GET) exige a permissão da tela ou de uma tela que usa a lista (security/Leitura).
public enum Permissao {
    USUARIO_GERENCIAR,
    CLIENTE_GERENCIAR,
    PRODUTO_GERENCIAR,
    JOIA_GERENCIAR,
    CATEGORIA_GERENCIAR,
    FORNECEDOR_GERENCIAR,
    GRUPO_GERENCIAR,
    NCM_GERENCIAR,
    TRANSPORTADORA_GERENCIAR,
    EMPRESA_GERENCIAR,
    MOSTRUARIO_GERENCIAR,
    COMISSAO_GERENCIAR,
    CONSIGNACAO_GERENCIAR,
    ACERTO_CONSIGNACAO_GERENCIAR,
    ACERTO_JOIA_GERENCIAR,
    NOTA_FISCAL_GERENCIAR,
    NOTA_FISCAL_EMITIR,
    NOTA_FISCAL_CANCELAR,
    NOTA_FISCAL_CORRIGIR,
    SPC_CONSULTAR,
    SPC_REGISTRAR,
    PLANEJADOR_ROTA_GERENCIAR,
    BACKUP_GERENCIAR,
    // configuração do e-mail de envio (SMTP) na tela de Sistema: só o perfil ADMIN (guarda credenciais)
    CONFIGURACAO_EMAIL_GERENCIAR,
    MONTAGEM_GERENCIAR,
    AGENDA_GERENCIAR,
    // só existe para a tela de perfis: o backend não a verifica (o GET da agenda exige apenas login)
    AGENDA_VISUALIZAR,
    // financeiro 6.0 (contas a pagar, cadastros financeiros e movimentação de contas): concedidas só ao perfil ADMIN na V64
    CONTA_PAGAR_VISUALIZAR,
    CONTA_PAGAR_GERENCIAR,
    CONTA_PAGAR_PAGAR,
    CONTA_PAGAR_ESTORNAR,
    CADASTRO_FINANCEIRO_GERENCIAR,
    MOVIMENTACAO_VISUALIZAR,
    MOVIMENTACAO_GERENCIAR,
    // financeiro 6.1 (contas a receber): concedidas só ao perfil ADMIN na V67; CONTA_RECEBER_ESTORNAR isolada não dá acesso às telas
    CONTA_RECEBER_VISUALIZAR,
    CONTA_RECEBER_GERENCIAR,
    CONTA_RECEBER_RECEBER,
    CONTA_RECEBER_ESTORNAR,
    // financeiro 3A (link de pagamento InfinitePay): configuração da InfiniteTag e da chave da API, só o perfil ADMIN (V73)
    INFINITEPAY_GERENCIAR,
    // financeiro 6.3 (crédito do cliente): concedidas só ao perfil ADMIN na V76
    CREDITO_CLIENTE_VISUALIZAR,
    CREDITO_CLIENTE_GERENCIAR,
    CREDITO_CLIENTE_APLICAR,
    // financeiro 3B (baixa automática InfinitePay): fila de revisão dos pagamentos; concedidas só ao perfil ADMIN na V80
    INFINITEPAY_REVISAO_VISUALIZAR,
    INFINITEPAY_REVISAO_RESOLVER,
    // financeiro 6.7: fluxo de caixa e indicadores de consignação (somente leitura); concedidas só ao perfil ADMIN na V84
    FLUXO_CAIXA_VISUALIZAR,
    INDICADOR_CONSIGNACAO_VISUALIZAR,
    // financeiro 6.11: baixa com desconto total (valor total zero, fora do caixa); concedidas só ao perfil ADMIN na V91
    CONTA_RECEBER_DESCONTO_TOTAL,
    CONTA_PAGAR_DESCONTO_TOTAL,
    // configuração da empresa por tela (etapa 2H): marca, textos e cores (perfil ADMIN; depois imagens, rótulos, etiquetas e impressos)
    CONFIGURACAO_EMPRESA_GERENCIAR,
    // configuração do sistema por tela (etapa 2H): módulos e regras; não é concedida a nenhum perfil comum (será do SUPER_ADMIN)
    CONFIGURACAO_SISTEMA_GERENCIAR,
    // links úteis da página /links (etapa 2H, fatia E): ver e cadastrar/editar/excluir/ordenar
    LINKS_VISUALIZAR,
    LINKS_GERENCIAR,
    // ver pedidos (V106: concedida a todos os perfis que já existiam)
    PEDIDO_VISUALIZAR
}
