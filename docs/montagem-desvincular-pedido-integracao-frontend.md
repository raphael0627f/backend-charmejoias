# Montagem: desvincular pedido retira da consignação o que ele incluiu

Ao desvincular um pedido, os produtos que ele havia incluído nas consignações da montagem ("Adicionar pendentes") são retirados delas.
Retira-se somente o que ficou registrado pelo pedido (nunca o que foi adicionado manualmente), limitado ao que a consignação ainda tem; linha que zera é removida.
Tudo ou nada, em uma transação. Sem migration. Permissão: `MONTAGEM_GERENCIAR`.

## 1. Prévia (sem nenhum efeito) — obrigatória antes de desvincular
`GET /montagens/{id}/pedidos/{pedidoId}/desvincular-previa`

```json
{
  "pedidoId": 5,
  "podeDesvincular": true,
  "bloqueios": [],
  "retirados": [{ "consignacaoId": 9, "produtoId": "uuid", "produtoNome": "…", "produtoVariacaoId": null, "quantidade": 4 }],
  "naoRetirados": [{ "pedidoProdutoId": 1, "consignacaoId": 9, "descricao": "…", "quantidade": 4, "motivo": "Registro anterior à identificação do produto: …" }],
  "totalUnidades": 4, "totalProdutos": 1, "consignacaoIds": [9]
}
```
- Resumo sugerido: "Serão retirados `totalUnidades` unidade(s) de `totalProdutos` produto(s) da(s) consignação(ões) `consignacaoIds`."
- `bloqueios` não vazio => `podeDesvincular=false`: exibir as mensagens (formais) e não permitir desvincular.
- `naoRetirados` (registros antigos): não são retirados; avisar o usuário para ajustar a consignação manualmente.
- Pedido que não está na montagem: 404.

## 2. Desvincular
`DELETE /montagens/{id}/pedidos/{pedidoId}` (mesmo endpoint de antes; o corpo da resposta MUDOU)

```json
{ "montagem": { …MontagemResponseDTO igual ao retorno anterior… }, "retirados": [ … ], "naoRetirados": [ … ] }
```
O que era o corpo inteiro agora está em `montagem`. Após o retorno, recarregar conferência e consignações.

## 3. Erros (`menssage`, HTTP 400, `ItemInvalidoException`; várias mensagens separadas por espaço)
- "A consignação N está confirmada e não pode ter produtos retirados."
- "A consignação N possui pré-acerto e não pode ter produtos retirados."
- "A montagem N está CONCLUIDA|CANCELADA e não pode ser alterada."
- 404: "O pedido P não está vinculado à montagem M".
Consignação cancelada: nada é retirado dela (não conta como conteúdo) e o desvínculo segue.
