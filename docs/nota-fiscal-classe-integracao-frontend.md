# Nota fiscal por classe de item e remoção da rota /joias - contrato para o frontend (etapa 2E, fatia D)

## 1. Itens da nota por classe
`POST /notas-fiscais` e `PUT /notas-fiscais/{id}` (itens `NotaFiscalItemRequestDTO`) ganham o campo opcional **`classe`** (`PRODUTO` | `JOIA`). Ausente = `PRODUTO`. O `produtoId` continua sendo o id do produto; a classe informada precisa ser a do produto.

- Resposta (`NotaFiscalItemResponseDTO`): sem mudança; `produto.classe` já vem no produto embutido.
- Com o módulo `joias` **desligado** (`GET /configuracao-empresa`, `modulos.joias = false`): qualquer item com `classe = JOIA`, ou com produto de classe JOIA, responde **400** com a mensagem `A emissão de nota fiscal com joias não está habilitada para esta empresa.`
- Com o módulo ligado, classe diferente da do produto responde **400**: `O produto {sku} é da classe {classeDoProduto} e não pode ser usado em uma nota fiscal com itens da classe {classeInformada}.` (exemplo: `O produto 0001J é da classe JOIA e não pode ser usado em uma nota fiscal com itens da classe PRODUTO.`)
- A busca do item na tela deve filtrar pela classe escolhida (`GET /produtos?classe=`, `GET /produtos/busca-exata?termo=&classe=`).
- Regra fiscal: o NCM, a origem e a descrição vêm do produto, igual ao produto comum; nada específico de joia foi criado (CFOP continua escolhido por item entre os de `cfops-disponiveis`). Confirmar com o contador se a nota de joias exige tratamento próprio.
- Não há mudança no fluxo de emissão (`/emitir`); o contrato só valida a classe ao gravar o rascunho.

## 2. Rota `/joias` removida
`/joias` (GET/POST/PUT/DELETE e demais subrotas) **não existe mais** no backend (módulo `joia` removido). Joia é cadastrada e consultada como produto de classe JOIA (`/produtos`, contrato da fatia B). As tabelas `joias` e `joias_grupos` são removidas do banco pela migration V99 (etapa 2G; idempotente, aborta se houver joia não migrada pela V97).
`DELETE /grupos/{id}` e a troca de tipo do grupo passam a considerar só clientes e produtos (`produtos_grupos`).

## 3. Pedido tipo JOIA (sem mudança de contrato)
O backend já aceita pedido `tipo = JOIA` (fatia C). Pedido JOIA não tem item avulso: `PUT /pedidos/{id}/itens/{itemId}/produto` responde 400 `Pedidos do tipo JOIA não possuem item avulso. Id: {id}`.

## 4. Acerto Joia: consignação já usada em outro acerto (400)
`POST /acertos-joia` e `PUT /acertos-joia` (consignações, maletas e acessórios) recusam com **400** a consignação que já está incluída em outro acerto de joia: `A consignação {id} já está incluída no acerto de joia {idDoAcerto}.` Na edição o próprio acerto é ignorado e as consignações que já faziam parte dele continuam valendo (acertos antigos com consignação repetida seguem editáveis); só as que entram na edição são conferidas. A tela deve oferecer apenas consignações livres (e as do próprio acerto, na edição).

Também responde **400** quando a mesma consignação aparece mais de uma vez na própria requisição (por exemplo em kits e em maletas): `A consignação {id} foi informada mais de uma vez no acerto de joia.` Vale na criação e na edição; um acerto antigo que já tenha repetição no banco continua editável desde que a requisição não repita.

## 5. Módulo `joias` desligado e pedido tipo JOIA
Decisão mantida: com o módulo desligado a API ainda aceita pedido/consignação de tipo JOIA com produto de classe JOIA (pode haver legado); o módulo só controla o cadastro de produto de classe JOIA, o Acerto Joias e a nota fiscal com joias.
