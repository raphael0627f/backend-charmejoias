# Leituras com permissão - contrato para o frontend

Antes, todo `GET` só exigia login. Agora cada leitura exige **uma** das permissões da linha (a da própria tela ou a de uma tela que usa a lista como seletor). Sem ela: `403` no padrão `menssage`. Escritas não mudaram. O ADMIN tem todas.

## Permissão nova
`PEDIDO_VISUALIZAR` (V106): concedida a todos os perfis que já existiam, menos `SUPER_ADMIN`. Perfis criados depois precisam marcá-la na tela de perfis. Quem está logado só recebe após novo login. Incluir no tipo `Permissao` do front.

## Rota do front -> permissão (menu e guardas)
| Tela | Permissão |
|---|---|
| `/pedidos`, `/pedidos/separacao` | `PEDIDO_VISUALIZAR` |
| `/montagem-mostruario` | `MONTAGEM_GERENCIAR` |
| `/agenda` | `AGENDA_VISUALIZAR` ou `AGENDA_GERENCIAR` |
| `/etiquetas` | `PRODUTO_GERENCIAR` ou `JOIA_GERENCIAR` |

As demais rotas de `module-permissions.ts` ficam como estão. No painel inicial (`/`), cartões, pedidos recentes e busca global devem chamar só o que o usuário pode ler.

## Rota da API -> permissões aceitas
| Rota | Qualquer uma de |
|---|---|
| GET /usuarios, /usuarios/{id}; /perfis, /perfis/{id} | `USUARIO_GERENCIAR` |
| GET /clientes, /clientes/{id} | `CLIENTE_GERENCIAR`, `CONSIGNACAO_GERENCIAR`, `ACERTO_CONSIGNACAO_GERENCIAR`, `ACERTO_JOIA_GERENCIAR`, `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR`, `PEDIDO_VISUALIZAR`, `MONTAGEM_GERENCIAR`, `PLANEJADOR_ROTA_GERENCIAR`, `SPC_CONSULTAR`, `SPC_REGISTRAR`, `CONTA_RECEBER_VISUALIZAR`, `CONTA_RECEBER_GERENCIAR`, `CONTA_RECEBER_RECEBER` |
| GET /notas-fiscais (lista, detalhe, XML, DANFE, PDFs, XMLs) | `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR` |
| GET /pedidos (lista, contagem, detalhe, relatórios) | `PEDIDO_VISUALIZAR`, `MONTAGEM_GERENCIAR` |
| GET /montagens (lista, detalhe, conferência, relatório) | `MONTAGEM_GERENCIAR` |
| GET /mostruarios | `MOSTRUARIO_GERENCIAR`, `CONSIGNACAO_GERENCIAR`, `MONTAGEM_GERENCIAR`, `PEDIDO_VISUALIZAR`, `PRODUTO_GERENCIAR` |
| GET /consignacoes (lista, detalhe, relatório) | `CONSIGNACAO_GERENCIAR`, `ACERTO_CONSIGNACAO_GERENCIAR`, `ACERTO_JOIA_GERENCIAR`, `CLIENTE_GERENCIAR`, `MONTAGEM_GERENCIAR`, `PLANEJADOR_ROTA_GERENCIAR`, `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR`, `CONTA_RECEBER_VISUALIZAR`, `CONTA_RECEBER_GERENCIAR`, `CONTA_RECEBER_RECEBER` |
| GET /pre-acertos-consignacao | `CONSIGNACAO_GERENCIAR`, `ACERTO_CONSIGNACAO_GERENCIAR`, `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR`, `PLANEJADOR_ROTA_GERENCIAR`, `CONTA_RECEBER_VISUALIZAR`, `CONTA_RECEBER_GERENCIAR`, `CONTA_RECEBER_RECEBER` |
| GET /acertos-consignacao | `ACERTO_CONSIGNACAO_GERENCIAR`, `CONSIGNACAO_GERENCIAR`, `CLIENTE_GERENCIAR`, `CONTA_RECEBER_VISUALIZAR`, `CONTA_RECEBER_GERENCIAR`, `CONTA_RECEBER_RECEBER`, `PLANEJADOR_ROTA_GERENCIAR`, `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR` |
| GET /acertos-joia (e relatórios) | `ACERTO_JOIA_GERENCIAR` |
| GET /produtos (lista, busca, detalhe, imagem); /variacoes | `PRODUTO_GERENCIAR`, `JOIA_GERENCIAR`, `CONSIGNACAO_GERENCIAR`, `ACERTO_CONSIGNACAO_GERENCIAR`, `ACERTO_JOIA_GERENCIAR`, `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR`, `PEDIDO_VISUALIZAR`, `MONTAGEM_GERENCIAR`, `PLANEJADOR_ROTA_GERENCIAR`, `MOSTRUARIO_GERENCIAR` |
| GET /produtos/proximo-sku, /sku-disponivel; POST /etiquetas/produtos | `PRODUTO_GERENCIAR`, `JOIA_GERENCIAR` |
| GET /categorias | `CATEGORIA_GERENCIAR`, `PRODUTO_GERENCIAR`, `JOIA_GERENCIAR` |
| GET /grupos | `GRUPO_GERENCIAR`, `CLIENTE_GERENCIAR`, `PEDIDO_VISUALIZAR`, `PRODUTO_GERENCIAR`, `JOIA_GERENCIAR` |
| GET /ncms | `NCM_GERENCIAR`, `PRODUTO_GERENCIAR`, `JOIA_GERENCIAR`, `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR` |
| GET /cfop, /csosn | `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR`, `PRODUTO_GERENCIAR`, `JOIA_GERENCIAR` |
| GET /fornecedores | `FORNECEDOR_GERENCIAR`, `PRODUTO_GERENCIAR`, `JOIA_GERENCIAR` |
| GET /transportadoras | `TRANSPORTADORA_GERENCIAR`, `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR` |
| GET /empresas | `EMPRESA_GERENCIAR`, `NOTA_FISCAL_GERENCIAR`, `NOTA_FISCAL_EMITIR`, `NOTA_FISCAL_CANCELAR`, `NOTA_FISCAL_CORRIGIR` |
| GET /comissoes | `COMISSAO_GERENCIAR`, `ACERTO_CONSIGNACAO_GERENCIAR`, `CONSIGNACAO_GERENCIAR` |
| GET /agenda/marcadores | `AGENDA_VISUALIZAR`, `AGENDA_GERENCIAR` |
| GET /spc/** (catálogo, consultas, registros) | `SPC_CONSULTAR`, `SPC_REGISTRAR` |

Continuam como antes: rotas financeiras, InfinitePay, fluxo de caixa, indicadores, backups, e-mail, configuração da empresa, links, planejador de rotas, `/cidades`, `/auth/me` e a identidade pública (`GET /configuracao-empresa`, logo, ícone, favicon).

## Outras mudanças
- `POST /etiquetas/produtos` sem `inicio` (ou menor que 1): `400` "Informe a posição inicial das etiquetas (a partir de 1)."
- Usuários: login novo ou alterado que difira de outro só em maiúsculas ou espaços nas pontas: `409` "Login indisponível. Informe outro nome de usuário." Contas existentes e a autenticação não mudam.
- `GET /configuracao-empresa/admin/impressos` ganha `layouts: [{ "arquivo": "relConsigJoiasBeijo.jasper", "rotulo": "Consignação – modelo Beijo Semi-Joias" }]`. `layoutsDisponiveis` continua; o `PUT` segue enviando o nome do arquivo.
