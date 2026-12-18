# Nota fiscal por classe de item e remoção da rota /joias - contrato para o frontend (etapa 2E, fatia D)

## 1. Itens da nota por classe
`POST /notas-fiscais` e `PUT /notas-fiscais/{id}` (itens `NotaFiscalItemRequestDTO`) ganham o campo opcional **`classe`** (`PRODUTO` | `JOIA`). Ausente = `PRODUTO`. O `produtoId` continua sendo o id do produto; a classe informada precisa ser a do produto.

- Resposta (`NotaFiscalItemResponseDTO`): sem mudança; `produto.classe` já vem no produto embutido.
- Com o módulo `joias` **desligado** (`GET /configuracoes-empresa`, `modulos.joias = false`): qualquer item com `classe = JOIA`, ou com produto de classe JOIA, responde **400** com a mensagem `A emissão de nota fiscal com joias não está habilitada para esta empresa.`
- Com o módulo ligado, classe diferente da do produto responde **400**: `O produto {sku} é da classe {classeDoProduto} e não pode ser usado em uma nota fiscal com itens da classe {classeInformada}.` (exemplo: `O produto 0001J é da classe JOIA e não pode ser usado em uma nota fiscal com itens da classe PRODUTO.`)
- A busca do item na tela deve filtrar pela classe escolhida (`GET /produtos?classe=`, `GET /produtos/busca-exata?termo=&classe=`).
- Regra fiscal: o NCM, a origem e a descrição vêm do produto, igual ao produto comum; nada específico de joia foi criado (CFOP continua escolhido por item entre os de `cfops-disponiveis`). Confirmar com o contador se a nota de joias exige tratamento próprio.
- Não há mudança no fluxo de emissão (`/emitir`); o contrato só valida a classe ao gravar o rascunho.

## 2. Rota `/joias` removida
`/joias` (GET/POST/PUT/DELETE e demais subrotas) **não existe mais** no backend (módulo `joia` removido). Joia é cadastrada e consultada como produto de classe JOIA (`/produtos`, contrato da fatia B). As tabelas `joias` e `joias_grupos` continuam no banco (sem uso pelo código); a remoção fica para uma versão posterior.
`DELETE /grupos/{id}` e a troca de tipo do grupo passam a considerar só clientes e produtos (`produtos_grupos`).

## 3. Pedido tipo JOIA (sem mudança de contrato)
O backend já aceita pedido `tipo = JOIA` (fatia C). Pedido JOIA não tem item avulso: `PUT /pedidos/{id}/itens/{itemId}/produto` responde 400 `Pedidos do tipo JOIA não possuem item avulso. Id: {id}`.
