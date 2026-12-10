# Vínculo em lote de produtos ao item avulso (pedido em separação) — contrato para o front

Branch `fix/rota-acerto` · sem migration · sem prefixo `/api` · erros em `RestErrorMenssage` (`menssage`).

## Listagem dos produtos da bandeja
Nada novo: `GET /produtos?categoriaId=<id da categoria BANDEJA>&ativo=true&busca=...&page=0&size=...` (já paginado e filtrável).

## Endpoint
`PUT /pedidos/{id}/itens/{itemId}/produtos`

```json
{ "itens": [ { "produtoId": "uuid", "produtoVariacaoId": null, "quantidade": 4 }, { "produtoId": "uuid", "produtoVariacaoId": 12, "quantidade": 3 } ] }
```
- `itens`: de 1 a 200; cada um com `produtoId` e `quantidade` inteira ≥ 1 (**obrigatória**, diferente do endpoint individual); `produtoVariacaoId` obrigatório quando o produto tem variações ativas.
- A soma das quantidades não pode passar das unidades disponíveis do item (`quantidade − quantidadeCancelada`). **O que sobrar continua como item avulso** (mesma divisão do vínculo individual); se a soma for igual ao disponível (e nada cancelado), o próprio item original vira o último produto da lista, como hoje.
- **Atômico (tudo ou nada):** todos os produtos e variações são validados antes de qualquer alteração e a operação é uma única transação; qualquer recusa não deixa nada vinculado.
- Mesma regra e permissões do `PUT /pedidos/{id}/itens/{itemId}/produto`: pedido em separação, pedido não JOIA, item avulso (ou com `aceitaTrocaVinculo`), produto e variação ativos; trocar vínculo de item já vinculado volta o item a "não separado". Itens novos nascem com `aceitaTrocaVinculo` e não separados.
- **Produto repetido (mesmo `produtoId` e `produtoVariacaoId`) na lista é recusado**: some as quantidades numa linha.
- Resposta: `200` com o `PedidoResponseDTO` completo, igual ao endpoint individual.

## Erros (400/404, `menssage`)
| situação | mensagem |
|---|---|
| lista vazia / ausente | "Informe ao menos um produto." |
| mais de 200 | "Informe no máximo 200 produtos por vez." |
| quantidade ausente ou < 1 | "Informe a quantidade de cada produto (mínimo 1)." |
| produto repetido | "O produto <id> foi informado mais de uma vez (some as quantidades em uma linha)." |
| soma acima do disponível | "A soma das quantidades (N) ultrapassa as unidades disponíveis do item (M)." |
| demais | as mesmas do vínculo individual (separação, item não trocável, produto/variação inativo, variação obrigatória, 404 de pedido/item) |
