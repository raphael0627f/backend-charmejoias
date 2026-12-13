# Pedido: status REVISAO (alternador dentro de SEPARADO)

Novo valor do enum `StatusPedido`: `REVISAO` (ordem: ... SEPARADO, REVISAO, ENVIADO, CANCELADO). Migration V93 (CHECK de `pedidos.status`). Permissão: a mesma já usada para mudar status/separar o pedido (nenhuma nova).

## Transições (`PUT /pedidos/status` e lote `PUT /pedidos/status/lote`)
- SEPARADO → REVISAO (só a partir de SEPARADO). Recusa se o pedido pertence a montagem CONCLUIDA/CANCELADA: "O pedido N pertence à montagem M, que está CONCLUIDA, e não pode entrar em revisão."
- REVISAO → SEPARADO ("Concluir revisão"): exige todos os itens disponíveis separados e sem avulso/bandeja pendente; senão 400 "O pedido N ainda tem itens não separados." e permanece em REVISAO.
- REVISAO → ENVIADO / CANCELADO / outros: 400 "Não é possível mudar o pedido N de REVISAO para X". Para cancelar ou enviar, voltar antes a SEPARADO. (Cancelar todos os itens continua cancelando o pedido, como antes.)
- Sem "desfazer": cada ação abaixo grava na hora.

## O que fica liberado com o pedido em REVISAO
| Ação | Endpoint | Observações |
|---|---|---|
| Marcar/desmarcar separado | `PUT /pedidos/{id}/itens/{itemId}/separado` | agora também em REVISAO |
| Vincular/trocar produto | `PUT /pedidos/{id}/itens/{itemId}/produto` | agora também em REVISAO; trocar produto desmarca o separado |
| Incluir itens | **novo** `POST /pedidos/{id}/itens` body `[PedidoProdutoRequestDTO]` (produtoId, produtoVariacaoId, quantidade, preco, ...) | só acrescenta. Item igual (mesmo produto/variação/preço) soma a quantidade ao existente. Itens novos/alterados ficam NÃO separados. Retorna o pedido |
| Alterar quantidade | **novo** `PUT /pedidos/{id}/itens/{itemId}/quantidade` body `{ "quantidade": N, "motivo": "..." }` | `quantidade` = nova quantidade DISPONÍVEL (quantidade − cancelada), ≥ 1. Aumentar soma à quantidade. Reduzir vira cancelamento parcial (item continua visível com a cancelada) e EXIGE `motivo` (≥ mínimo do cancelamento). Zero: usar cancelar item. Igual à atual: nada muda. O item volta a não separado. Preço NÃO muda |
| Cancelar item | `PUT /pedidos/{id}/itens/{itemId}/cancelar` | regra existente |
Continuam bloqueados: preço, cliente, categoria, data, mostruário e remover item (`PUT /pedidos` só vale em PRODUCAO/PENDENTE). Itens divididos por vínculo são linhas independentes: não há soma a respeitar.
Fora de REVISAO, incluir itens/alterar quantidade → 400 "Esta alteração só é permitida com o pedido em revisão. Id: N".

## Efeitos em outras áreas
- Listagens/filtros/contagem (`GET /pedidos`, `/pedidos/contagem`): `REVISAO` é status próprio (`porStatus.REVISAO`). A fila de separação deve filtrar só `SEPARACAO` (front).
- Relatório: rótulo "Em revisão". Planejador de Rotas: pedido em revisão não é listado para "deixar" (o já gravado segue válido).
- Montagem: pedido em REVISAO conta como NÃO separado → a conferência bloqueia concluir a montagem ("pedidos ainda não separados").
