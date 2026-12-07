# Excedente do pré-acerto (recebimento manual acima do saldo) — contrato para o front

Branch `feat/excedente-pre-acerto` · migration **V88** · escopo: **somente recebimento MANUAL** em Contas a Receber
(`POST /contas-receber/{id}/recebimentos`) de título **originado de PRÉ-ACERTO**. Link/baixa automática da InfinitePay,
recebimento em lote, recebimento no ato e demais títulos **não mudam** (continuam recusando valor acima do saldo).

## Como funciona
Se o cliente paga a mais no pré-acerto, o **principal que abate o título fica limitado ao saldo em aberto** e a diferença vira
**excedente do pré-acerto**, `A_DESTINAR`, igual ao excedente do acerto: depois vira **CRÉDITO** do cliente ou **DEVOLUÇÃO** (título a pagar).
O dinheiro **total** entra no banco (uma única movimentação de entrada).

`valorTotal = principalAbatido + valorExcedente + juros + multa − desconto`
(onde `principalAbatido + valorExcedente` é o `valorPrincipal` que o usuário digitou). Juros/multa/desconto seguem a regra atual.

## 1) Recebimento — request
`POST /contas-receber/{id}/recebimentos` (mesmo corpo de hoje) + um campo novo opcional:

| campo | tipo | observação |
|---|---|---|
| `valorPrincipal` | decimal | pode ser **maior que o saldo em aberto** SOMENTE se o título for de pré-acerto |
| `aceitaExcedente` | boolean (opcional) | `true` = o usuário confirmou o aviso do excedente |

Fluxo no front (mesmo padrão do aceite do ajuste do pré-acerto):
1. Título com `permiteExcedente = true` e `valorPrincipal > valorAberto`: mostrar o aviso antes de enviar:
   *"O valor informado supera o saldo em aberto em R$ X; a diferença será registrada como excedente a destinar (crédito ou devolução)."*
2. Enviar com `aceitaExcedente: true`.
3. Se o front enviar sem `aceitaExcedente`, o backend responde **409** `{ "menssage": "O valor informado supera o saldo em aberto em R$ X; a diferença de R$ X será registrada como excedente a destinar (crédito ou devolução). Confirme para prosseguir." }` e **nada é gravado**.
4. Título que **não** é de pré-acerto: continua **400** "O valor principal não pode ser superior ao valor em aberto (R$ ...)." (mesmo com `aceitaExcedente`).
5. Título cancelado/já recebido: continua recusando.

## 2) Recebimento — resposta (pergunta 3)
`RecebimentoDTOs.Resultado` ganha o campo **`excedente`** (nulo quando não houve):
```json
"excedente": { "id": 12, "valor": 30.00, "situacao": "A_DESTINAR", "destino": null, "origem": "PRE_ACERTO", "criadoEm": "..." }
```
`recebimento` (e os recebimentos do detalhe do título) ganham **`valorExcedente`** (0.00 quando não há) — o `valorPrincipal` do recebimento é o **abatido** (≤ saldo).

## 3) Título exposto ao front (pergunta 5)
`ContaReceberDetalheDTO` e o resumo/lista ganham **`permiteExcedente`** (boolean): `true` só quando `origem.tipo == "PRE_ACERTO"`, título não cancelado e não recebido.
`origem.tipo` já existe (`PRE_ACERTO` | `ACERTO` | ...). Liberar o valor acima do saldo na tela **somente** com `permiteExcedente`.

## 4) Destino do excedente (pergunta 1) — endpoints REAPROVEITADOS
Não há endpoint novo. Valem para os dois tipos de excedente:
- `GET /excedentes-acerto?situacao=&busca=&page=&size=` (lista inclui os do pré-acerto)
- `GET /excedentes-acerto/{id}` · `POST /excedentes-acerto/{id}/destinar` `{destino: CREDITO|DEVOLUCAO, vencimento?}` · `POST /excedentes-acerto/{id}/desfazer-destino` `{motivo}`
- Permissões iguais às do acerto (`CREDITO_CLIENTE_GERENCIAR`; DEVOLUÇÃO exige também `CONTA_PAGAR_GERENCIAR`).

`ExcedenteDTOs.Item` (lista/detalhe) ganha: **`origem`** (`"ACERTO"` | `"PRE_ACERTO"`), **`preAcertoId`**, **`contaReceberId`**, **`recebimentoId`** (nulos no excedente do acerto);
**`acertoId` passa a ser nulo** no excedente do pré-acerto (o front não pode assumir que sempre existe).
`ExcedenteDTOs.Resumo` ganha **`origem`**.

## 5) Resumo financeiro do pré-acerto (pergunta 2)
O bloco `excedenteAcerto` do resumo do **acerto** continua igual (agora com `origem: "ACERTO"`).
O resumo financeiro do **documento pré-acerto** ganha o campo novo **`excedentesPreAcerto`**: lista de `Resumo` (`origem: "PRE_ACERTO"`), um por recebimento que gerou excedente (cancelados não aparecem); e, havendo algum `A_DESTINAR`, o `aviso` orienta a destinar.

## 6) Listas do cliente (pergunta 4)
- **Lotes de crédito** (`CreditoClienteDTOs.Lote`): `origemTipo` ganha o valor **`EXCEDENTE_PRE_ACERTO`** (além de `EXCEDENTE_ACERTO` e `LANCAMENTO_MANUAL`); novo campo **`preAcertoId`** (e `consignacaoId` preenchido); `acertoId` fica nulo nesse caso. No extrato, `origemTipo`/ids seguem a mesma regra.
- **Devolução a pagar** (`ContaPagar` detalhe/resumo): `origem` continua `"DEVOLUCAO_CLIENTE"` (+ `excedenteId`); novo campo **`excedenteOrigem`** (`"ACERTO"` | `"PRE_ACERTO"`; nulo se não for devolução). Descrição do título: `DEVOLUÇÃO - CONS. Nº X - PRÉ-ACERTO Nº Y`.

## 7) Estorno do recebimento que gerou excedente
`POST /contas-receber/recebimentos/{id}/estornar` (igual): se o excedente está `A_DESTINAR`, é **cancelado junto** (evento no histórico); se já foi destinado (CRÉDITO ou DEVOLUÇÃO) o estorno é **bloqueado** com 400:
*"O recebimento gerou um excedente já destinado (crédito|devolução). Desfaça o destino do excedente antes de estornar o recebimento."*
Idem ao **cancelar o título**.

## 8) Sem dupla contagem com o acerto
O excedente do acerto continua = recebido (principal abatido dos títulos do pré-acerto) − valor do acerto. O excedente do pré-acerto é dinheiro recebido **acima** do principal do título e **não entra** nessa conta; o mesmo dinheiro nunca vira dois excedentes.

## 9) Fluxo de Caixa e Indicadores
O Fluxo de Caixa realizado soma o `valor_total` do recebimento por data de recebimento: **inclui o excedente** (é dinheiro que entrou no banco), na categoria do título do pré-acerto. Não é receita prevista (o previsto usa só o saldo em aberto do título) e não há entrada duplicada (uma única movimentação de banco). Destinar como crédito ou devolução não altera o caixa já realizado; a devolução paga sairá como despesa na data do pagamento do título a pagar.

## Erros (todos `RestErrorMenssage`, campo `menssage`)
- 409 excedente sem `aceitaExcedente` (texto acima).
- 400 valor acima do saldo em título que não é de pré-acerto; título cancelado/recebido; valores ≤ 0; desconto maior que a soma.
- 400 estorno/cancelamento bloqueado por excedente já destinado.
