# Correções do QA 6.8 — contrato para o front

Branch `fix/qa-6-8`. **Sem migration.** Erros: `RestErrorMenssage` (`menssage`). Complementa `ajustes-6-8-lote1-contrato-frontend.md`.

## 1) Erros do provedor fiscal (Contora) em mensagem formal
Em **todas** as rotas de nota fiscal (xml, xml-correcao, danfe/pdf, emissão, status/consulta, cancelamento, correção, cadastro de empresa) a falha do provedor deixa de vir como texto técnico bruto ("Erro na API da Contora: 401 - Bearer token ausente"). O detalhe técnico fica **só no log do backend** (sem token). Agora `menssage` é sempre texto para o usuário e o front pode exibi-lo como está:

| situação no provedor | status | `menssage` |
|---|---|---|
| credencial/configuração (401/403) | 502 | "Não foi possível acessar o provedor fiscal. Verifique a configuração da integração ou tente novamente." |
| documento/arquivo inexistente (404) | 502 | "O arquivo ou documento solicitado não foi encontrado no provedor fiscal." |
| recusa por dados (outros 4xx) | 502 | "O provedor fiscal recusou a solicitação. Verifique os dados da nota fiscal e tente novamente." |
| indisponível / erro do provedor / sem resposta (5xx, rede, tempo esgotado) | 503 | "O provedor fiscal está indisponível no momento. Tente novamente em instantes." |
| falha interna da integração | 502 | "Não foi possível concluir a operação com o provedor fiscal. Tente novamente ou contate o administrador do sistema." |

Nas rotas de arquivo (xml/xml-correcao/danfe) a mensagem de 502 por credencial/404 é: "Não foi possível obter o arquivo da nota fiscal no provedor fiscal. Verifique a configuração da integração ou tente novamente."
Front: mostrar `menssage`; 503 pode ter "Tentar novamente".

## 2) Conta a pagar de devolução do excedente: documento de origem
`ContaPagarDetalheDTO` e `ContaPagarResumoDTO` (detalhe e lista) ganham, além de `excedenteId`/`excedenteOrigem` (já existentes):
- **`documentoOrigemTipo`**: `"PRE_ACERTO"` | `"ACERTO"` (nulo se não for devolução)
- **`documentoOrigemId`**: número do **pré-acerto** (origem PRE_ACERTO) ou do **acerto** (origem ACERTO) — é este que o front deve exibir, **não** o `excedenteId`
- **`consignacaoId`**
Exibir: "Devolução ao cliente (pré-acerto Nº 388)" / "(acerto Nº N)". Descrição gerada do título: `DEVOLUÇÃO - CONS. Nº <consignação> - PRÉ-ACERTO Nº <pré-acerto>` (ou `- ACERTO Nº <acerto>`).

## 3) `POST /produtos/resolver-codigos`: produto inativo
Cada resultado ganha **`status`**: `"ENCONTRADO"` | `"NAO_ENCONTRADO"` | `"INATIVO"` e **`produtoInativo`** (`{id, nome, sku, codigoBarras, referencia}`, só quando `INATIVO`).
Compatibilidade: `encontrado` continua `true` só para `ENCONTRADO` (é o único adicionável); em `INATIVO`/`NAO_ENCONTRADO`, `produto` é `null` e `produtos` é `[]`. Também vale `INATIVO` quando o código é o SKU/código de barras de uma **variação inativa**. Resposta ganha o total **`inativos`** (além de `encontrados` e `naoEncontrados`, que **não** contam os inativos). Front: mostrar o inativo à parte ("produto inativo: <nome>"), sem permitir adicionar. Continua em lote (consultas fixas, não por código).

## 4) Mensagem do 403
Todo 403 passa a vir com mensagem formal e orientativa (o nome interno da permissão fica só no log):
"Você não possui permissão para executar esta ação. Solicite ao administrador do sistema a liberação."
Quando o endpoint conhece a permissão, a mensagem é específica, em linguagem de tela, por exemplo: "Para destinar o excedente é necessária a permissão de gerenciar o crédito do cliente. Solicite ao administrador do sistema a liberação." / "Para devolver o excedente ao cliente é necessária a permissão de gerenciar contas a pagar. ...". O front só precisa exibir `menssage` (não comparar com o texto antigo "Acesso negado.").
