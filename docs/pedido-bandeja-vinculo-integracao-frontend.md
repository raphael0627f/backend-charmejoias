# Item de bandeja: vínculo parcial e obrigatório na separação — contrato para o front

Branch `fix/rota-acerto` · sem migration · sem prefixo `/api` · erros em `RestErrorMenssage` (`menssage`).

## Vínculo parcial (já existente, agora também para o item de bandeja)
`PUT /pedidos/{id}/itens/{itemId}/produto` com `{ "produtoId", "produtoVariacaoId", "quantidade" }` — o mesmo endpoint do item avulso, sem mudança de contrato.
- `quantidade` opcional; ausente ou igual ao disponível (`quantidade − quantidadeCancelada`) = vínculo total (o próprio item passa a apontar para o produto escolhido).
- `quantidade` menor que o disponível = **divisão**: nasce uma linha nova com o produto escolhido e a quantidade informada (não separada); o item original **continua item de bandeja com a sobra** (vinculável) e, se estava separado, **volta a não separado**.
- Resposta: `PedidoResponseDTO` completo. Para continuar vinculando o restante, o front reconsulta/usa a resposta e repete a chamada para o item original (que mantém o mesmo `id`).
- Pedido em separação, não JOIA; demais regras e erros inalterados.

## Campo novo no item: `vinculoPendente`
`produtosResponse[].vinculoPendente` (boolean): `true` para item **avulso** e para item de **produto da categoria BANDEJA ainda não vinculado** (o original e a sobra de uma divisão); `false` nos demais (produto comum, item já vinculado/trocado, vindo de avulso). `aceitaVinculo` continua valendo para o botão "Alterar produto".

## Obrigatoriedade na separação
Item com `vinculoPendente = true` não pode ser separado:
- `PUT /pedidos/{id}/itens/{itemId}/separado` com `separado=true` → 400: *O item de bandeja "<produto>" do pedido N precisa ser vinculado a um produto cadastrado antes de ser separado.* (avulso mantém a mensagem própria). Desmarcar continua livre.
- `PUT /pedidos/status` para `SEPARADO` → 400 com a mesma mensagem se houver item de bandeja pendente **ainda não separado**.
- Nunca bloqueados: itens de bandeja já marcados como separados e pedidos já SEPARADO/ENVIADO/CANCELADO; pedidos JOIA e fora da separação não têm a exigência.
