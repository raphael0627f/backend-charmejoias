# Pedido: status REVISAO (alternador dentro de SEPARADO)

Novo valor do enum `StatusPedido`: `REVISAO` (ordem: ... SEPARADO, REVISAO, ENVIADO, CANCELADO). Migration V93 (CHECK de `pedidos.status`). Permissão: a mesma já usada para mudar status/separar o pedido (nenhuma nova).

## Transições (`PUT /pedidos/status` e lote `PUT /pedidos/status/lote`)
- SEPARADO → REVISAO (só a partir de SEPARADO). Recusa se o pedido pertence a montagem CONCLUIDA/CANCELADA: "O pedido N pertence à montagem M, que está CONCLUIDA, e não pode entrar em revisão."
- REVISAO → SEPARADO ("Concluir revisão"): exige todos os itens disponíveis separados e sem avulso/bandeja pendente; senão 400 "O pedido N ainda tem itens não separados." e permanece em REVISAO.
- REVISAO → ENVIADO / CANCELADO / outros: 400 "Não é possível mudar o pedido N de REVISAO para X". Para cancelar ou enviar, voltar antes a SEPARADO. (Em REVISAO não se cancela o último item disponível, ver abaixo.)
- Sem "desfazer": cada ação abaixo grava na hora.

## O que fica liberado com o pedido em REVISAO
| Ação | Endpoint | Observações |
|---|---|---|
| Marcar/desmarcar separado | `PUT /pedidos/{id}/itens/{itemId}/separado` | agora também em REVISAO |
| Vincular/trocar produto | `PUT /pedidos/{id}/itens/{itemId}/produto` | agora também em REVISAO; trocar produto desmarca o separado |
| Incluir itens | **novo** `POST /pedidos/{id}/itens` body `[PedidoProdutoRequestDTO]` (produtoId, produtoVariacaoId, quantidade, preco, ...) | só acrescenta. Item igual (mesmo produto/variação/preço) soma a quantidade ao existente. Itens novos/alterados ficam NÃO separados. Retorna o pedido |
| Alterar quantidade | **novo** `PUT /pedidos/{id}/itens/{itemId}/quantidade` body `{ "quantidade": N, "motivo": "..." }` | `quantidade` = nova quantidade DISPONÍVEL (quantidade − cancelada), ≥ 1. Aumentar soma à quantidade. Reduzir vira cancelamento parcial (item continua visível com a cancelada) e EXIGE `motivo` (≥ mínimo do cancelamento). Zero: usar cancelar item. Igual à atual: nada muda. O item volta a não separado. Preço NÃO muda |
| Cancelar item | `PUT /pedidos/{id}/itens/{itemId}/cancelar` | regra existente, EXCETO o último item disponível: em REVISAO é recusado (400, `menssage`: "Não é possível cancelar o último item de um pedido em revisão. Conclua a revisão e cancele o pedido."). Reduzir a quantidade a zero também é recusado. Fora de REVISAO, cancelar o último item continua cancelando o pedido |
Continuam bloqueados: preço, cliente, categoria, data, mostruário e remover item (`PUT /pedidos` só vale em PRODUCAO/PENDENTE). Itens divididos por vínculo são linhas independentes: não há soma a respeitar.
Fora de REVISAO, incluir itens/alterar quantidade → 400 "Esta alteração só é permitida com o pedido em revisão. Id: N".

## Efeitos em outras áreas
- Listagens/filtros/contagem (`GET /pedidos`, `/pedidos/contagem`): `REVISAO` é status próprio (`porStatus.REVISAO`). A fila de separação deve filtrar só `SEPARACAO` (front).
- Relatório: rótulo "Em revisão". Planejador de Rotas: pedido em revisão não é listado para "deixar" (o já gravado segue válido).
- Montagem: pedido em REVISAO conta como NÃO separado → a conferência bloqueia concluir a montagem ("pedidos ainda não separados").

## Fase 2: montagem (conferência, corrigir produtos)
Quando o pedido já foi incluído nas consignações da montagem e depois muda (item novo, quantidade maior/menor, troca de vínculo, item/pedido cancelado), a conclusão da montagem fica bloqueada até corrigir.

### Conferência (`GET /montagens/{id}/conferencia`) — campos NOVOS (os existentes não mudam)
- `pedidosAlterados: [pedidoId]` — pedidos já incluídos que mudaram (com sobra ou pendência).
- `sobras: [{pedidoId, pedidoProdutoId, consignacaoId, produtoId, produtoNome, produtoVariacaoId, quantidade}]` — o que ainda está na consignação e o pedido já não pede.
- `ok=false` quando há sobra. Concluir a montagem recusa com "... produtos do(s) pedido(s) N foram alterados após a inclusão; corrija na conferência". Pedido em REVISAO já entra em `pedidosNaoSeparados`.
- Montagem concluída/cancelada: nunca há sobra. Registros antigos (sem produto) não geram sobra (só são avisados pelo bloqueio existente, se houver pendência).

### Prévia (sem efeito)
`GET /montagens/{id}/corrigir-produtos-previa?pedidoId=&consignacaoId=` (ambos opcionais)
```json
{ "podeCorrigir": true, "bloqueios": [], "retirar": [{"consignacaoId":9,"produtoId":"uuid","produtoNome":"…","produtoVariacaoId":null,"quantidade":2}],
  "adicionar": [{"consignacaoId":9,"produtoId":"uuid","produtoNome":"…","produtoVariacaoId":null,"quantidade":2}],
  "totalUnidadesRetirar": 2, "totalUnidadesAdicionar": 2, "pedidosIds": [5] }
```
- `pedidoId`: corrige só esse pedido (senão, todos os alterados). `consignacaoId`: destino dos itens sem consignação registrada (obrigatório quando houver mais de uma consignação ativa; senão bloqueio "Informe a consignação de destino dos produtos do pedido N.").
- Bloqueios (`podeCorrigir=false`, textos formais): "A consignação N está confirmada/cancelada e não pode ser alterada.", "A consignação N possui pré-acerto e não pode ser alterada.", "O pedido N está em revisão; conclua a revisão antes de corrigir os produtos.", "A montagem N está CONCLUIDA|CANCELADA e não pode ser alterada.", "Não há produtos a corrigir na montagem N.". Pedido inexistente na montagem: 404.

### Corrigir
`POST /montagens/{id}/corrigir-produtos?pedidoId=&consignacaoId=` → `{ "conferencia": {…conferência recalculada…}, "retirados": [...], "adicionados": [...] }`.
Mesma transação, com locks: retira as sobras (nunca além do que a consignação tem; o adicionado à mão permanece), soma os pendentes e acerta os registros de inclusão. Com bloqueios: 400 (`menssage` com os textos acima, separados por espaço) e nada muda. Depois de corrigir, a conferência fica sem sobras e a conclusão libera sozinha. Revisão que não alterou nada não bloqueia. Permissão `MONTAGEM_GERENCIAR`.
