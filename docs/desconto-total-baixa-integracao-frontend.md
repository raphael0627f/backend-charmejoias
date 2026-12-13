# Baixa com desconto total (valor total zero) — Contas a Receber e Contas a Pagar — contrato para o front

Branch `feat/fluxo-forma-pagamento` · migration **V91** (aditiva) · sem prefixo `/api` · erros em `RestErrorMenssage` (`menssage`).

## Como funciona (sem botão e sem flag)
Nos endpoints de baixa **individual** existentes — `POST /contas-receber/{id}/recebimentos` e `POST /contas-pagar/{id}/pagamentos` — o backend **infere** o desconto total: quando `desconto = valorPrincipal + juros + multa` (valor total = 0). Nesse caso a baixa é gravada com **origem `DESCONTO`**: abate o título (RECEBIDO/PAGO) pelo principal, registra o desconto e o motivo, **sem banco, sem forma de pagamento e sem movimentação bancária** (fora do caixa).

Regras (todas no servidor; o front deve avisar antes):
| Regra | Resposta quando violada |
|---|---|
| Permissão `CONTA_RECEBER_DESCONTO_TOTAL` (receber) ou `CONTA_PAGAR_DESCONTO_TOTAL` (pagar) | 403 `menssage`: "Você não possui permissão para quitar com desconto total." |
| `valorPrincipal` = **saldo em aberto inteiro** (perdão só do saldo inteiro; vale com pagamento parcial já feito: o saldo restante) | 400: "O desconto total quita somente o saldo inteiro em aberto: informe o valor principal de R$ X." |
| `observacao` obrigatória, mínimo 5 caracteres (só neste caso) | 400: "Informe a observação (motivo do desconto total) com pelo menos 5 caracteres." |
| `bancoId` e `formaPagamentoId` | **podem ser omitidos** (se enviados, são ignorados). Nos demais casos continuam obrigatórios (400 "O banco é obrigatório." / "A forma de pagamento é obrigatória.") |
| `linkId` (receber) | recusado no desconto total: "O desconto total não pode ser registrado com link de pagamento." |
| Data | como hoje (obrigatória, não futura) |
| Total zero **sem** desconto total (ex.: valores inconsistentes) | segue recusado: "O valor total do recebimento/pagamento deve ser maior que zero." |
- **Fora do escopo** (mantêm total > 0): baixa em **lote**, baixa automática e link InfinitePay.
- Se o título ainda tiver encargos previstos (6.9), o desconto total os desconsidera: a regra é do saldo inteiro; juros/multa informados entram na conta (`desconto = principal + juros + multa`).

## Permissões
Chaves exatas: `CONTA_RECEBER_DESCONTO_TOTAL` e `CONTA_PAGAR_DESCONTO_TOTAL`. Vêm no token (authorities) como as demais; concedidas ao perfil **ADMIN** na V91 (é preciso **relogar** para o token novo). Rótulos nos avisos de acesso: "quitar contas a receber/pagar com desconto total".

## Campos nas respostas
- Recebimento (`ContaReceberDetalheDTO.Recebimento`, já tinha `origem`): `origem = "DESCONTO"`, `banco = null`, `formaPagamento = { id: null, nome: "Quitado com desconto" }`, `valorTotal = 0`, `desconto = principal + juros + multa`, `movimentacaoId = null`.
- Pagamento (`ContaPagarDetalheDTO.Pagamento`): **campo novo `origem`** (`"BANCO"` | `"DESCONTO"`); em `DESCONTO`: `banco = null`, `formaPagamento = { id: null, nome: "Quitado com desconto" }`, `valorTotal = 0`, `movimentacaoId = null`.
- Título (`ContaReceberDetalheDTO` / `ContaPagarDetalheDTO`): `totalDesconto` já soma o desconto concedido (inclui a quitação); `totalPago` não aumenta (não houve dinheiro). Histórico do título: evento "Título quitado com desconto de R$ X em <data> (sem entrada/saída de dinheiro). Motivo: ...".

## Estorno
Mesmo endpoint e mesma permissão de estorno (`.../recebimentos/{id}/estornar`, `.../pagamentos/{id}/estornar`, com `motivo`): para origem `DESCONTO` **não há movimentação** — marca o estorno e reabre o saldo do título (ABERTO ou parcial).

## Onde a origem DESCONTO NÃO aparece (não é dinheiro)
Fluxo de Caixa (cartões, gráfico, categorias, por banco, detalhe e exportação) e Situação do cliente (total recebido e último recebimento) a excluem, como já ocorre com a aplicação de crédito; os filtros de recebimento/pagamento por período ou banco nas listagens também a ignoram. Extrato do banco não muda (não há movimentação). Rota/pré-acerto/acerto contam o título como quitado (o principal abate normalmente).
