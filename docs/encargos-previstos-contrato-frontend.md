# Juros, multa e desconto previstos no título (6.9) — contrato para o front

Branch `feat/encargos-previstos` · migrations **V89** e **V90** · sem prefixo `/api` · erros em `RestErrorMenssage` (`menssage`).

## 1) Criar e editar (receber e pagar)
`POST/PUT /contas-receber` e `POST/PUT /contas-pagar` aceitam três campos opcionais (decimal, até 2 casas, ≥ 0):
`jurosPrevisto`, `multaPrevista`, `descontoPrevisto`.

- Criação: ausente = 0.
- Edição (PUT): **ausente = mantém o valor atual**; para remover, envie `0`.
- Com `parcelamento`, são os **totais**: o backend divide igualmente, com a diferença de centavos na última (inclusive quando os valores das parcelas são personalizados).
- Desconto deve ser **menor** que valor + juros + multa (em cada título/parcela). Senão: 400 "O desconto previsto deve ser inferior à soma do valor, dos juros e da multa."
  No parcelamento a mensagem identifica a parcela: "Parcela 2/3: o desconto previsto (R$ 2,00) deve ser inferior à soma do valor (R$ 1,00), dos juros (R$ 0,00) e da multa (R$ 0,00)."
- Edição permitida enquanto o título não estiver quitado nem cancelado. No título quitado (que só permite alterar a observação), enviar valor diferente → 400.
- Título editado com recebimento parcial: pode reduzir o previsto abaixo do já aplicado (o restante fica 0).

Não aceitam previstos (valor diferente de 0 → 400):
- títulos gerados pelo sistema (consignação, pré-acerto, acerto, devolução de excedente): "Títulos gerados pelo sistema não admitem juros, multa ou desconto previstos.";
- criação de **recorrência** (`POST /contas-pagar` com `recorrencia`);
- **lançamento em lote** de Contas a Pagar (a linha é recusada).

Título de recorrência já existente aceita previstos na edição individual, sem propagar à série.
Duplicar título: não há rota própria no backend; o front cria um título novo e, se quiser copiar os previstos, envia os três campos.

## 2) Resposta do título (lista, detalhe e parcelas)
| campo | significado |
|---|---|
| `jurosPrevisto`, `multaPrevista`, `descontoPrevisto` | o que foi digitado no título |
| `jurosPrevistoRestante`, `multaPrevistaRestante`, `descontoPrevistoRestante` | max(0, previsto − aplicado nos recebimentos/pagamentos não estornados) |
| `totalPrevisto` | saldo em aberto + juros restante + multa restante − desconto restante |

- Título quitado ou cancelado: restantes e `totalPrevisto` = 0.
- O desconto restante é limitado a saldo + juros + multa restantes − 0,01 (o total nunca zera nem fica negativo).
- Estorno devolve o restante automaticamente.
- `valorAberto`, totais da lista, Fluxo de Caixa e inadimplência **não mudam** (só principal).

## 3) Receber / pagar
- Individual: **request sem mudança**; `juros`, `multa`, `desconto` são os valores **finais** (previsto + acrescentado, calculado no front). Pré-preencher "Previsto no título" com os `...Restante`.
- Em lote: request sem mudança; o backend aplica o restante de cada título. `valorRecebido`/`valorPago` de cada item e o total da resposta já incluem os encargos. Não há endpoint de prévia: o total antes de confirmar é a soma de `totalPrevisto` dos títulos selecionados.

## 4) Link de pagamento InfinitePay
`POST` de geração (mesma rota e corpo):
- `valor` continua sendo o **PRINCIPAL** (de 1,00 até o saldo em aberto). **Não** envie o total com encargos.
- Ausente ou igual ao saldo em aberto → o link cobra `totalPrevisto` (principal + restantes). Menor que o saldo → link parcial, **sem encargos**.
- Limites: principal ≤ saldo (como antes); com encargos, o **total cobrado** deve ser ≥ 1,00.

`LinkResponse`:
| campo | significado |
|---|---|
| `valor` | **total cobrado** no link (o que o cliente paga; usado nos textos de WhatsApp/e-mail) |
| `valorPrincipal` | parte que abate o título |
| `juros`, `multa`, `desconto` | composição; `valor = valorPrincipal + juros + multa − desconto` |

Links anteriores: `valorPrincipal = valor` e encargos 0. A composição fica gravada no link e não muda se o título for editado depois.
Atenção: `descontoPix`/`descontoCartao` continuam sendo **percentuais** da InfinitePay; `desconto` é o valor em reais da composição.

**Recebimento manual com `linkId`:** preencha `valorPrincipal` = `link.valorPrincipal` e `juros`/`multa`/`desconto` = os do link (na tela, como "Previsto"); o usuário pode ajustar (por exemplo, somar ao desconto o desconto de PIX/cartão efetivamente concedido). Se o saldo em aberto hoje for menor que `link.valorPrincipal`, limite o principal ao saldo.

**Baixa automática:** separa principal, juros, multa e desconto pela composição do link (o desconto percentual de PIX/cartão, quando houver, soma-se ao desconto).

**Revisão InfinitePay, ação Aplicar:** em link **com encargos** e valor pago **menor** que o cobrado → 400 "O link inclui juros, multa ou desconto e o valor pago é menor que o cobrado. Registre o recebimento no título, informando o link de pagamento e os valores correspondentes." (links sem encargos não mudam).
A recusa é imediata, sem exigir `confirmarValorMenor`. No detalhe da revisão, `link.temEncargos` (boolean) indica o caso: não peça a confirmação de valor menor quando for `true`.

## 5) Revisão InfinitePay: avisos (pagamento não aprovado, estorno, cancelamento)
Itens com `motivoCodigo = EVENTO_INFORMATIVO` agora trazem `tituloId`, `tituloNumero`, `clienteNome`, `titulo` e `link` quando o `order_nsu` é de um link do sistema (inclusive itens já gravados). A única ação continua `IGNORAR`.
- `payment_failed`/`failed`: `motivo` = "O pagamento NÃO foi aprovado pela InfinitePay (payment_failed) e nenhum valor foi recebido. Nenhuma ação automática foi feita: o título e o link permanecem como estavam."
- `refunded`/`canceled`: textos próprios, sem mudança.
- Os filtros por título/cliente da lista alcançam os avisos recebidos a partir desta versão; os anteriores mostram os dados, mas não são encontrados por esses filtros.
- "Verificar pagamento" não considera esses avisos como pagamento aguardando revisão.

## 6) Situação financeira em lote (Planejador de Rotas)
`POST /pre-acertos-consignacao/situacao-financeira` — somente leitura. Permissão igual à do resumo financeiro do documento (`CONTA_RECEBER_VISUALIZAR`, `_GERENCIAR` ou `_RECEBER`); sem ela, 403.

Request: `{ "consignacaoIds": [8731, 8732] }` (até 500; repetidos são ignorados; lista vazia devolve `[]`).

Response: um item por consignação, na ordem pedida:
```json
[{ "consignacaoId": 8731, "preAcertoId": 285, "valorPreAcerto": 100.48, "possuiTitulo": true, "valorAbatido": 0.00, "saldoEmAberto": 100.48,
   "acertoConfirmado": false, "acertoId": null, "valorAcerto": 0.00, "valorEmAberto": 100.48, "valorExcedenteADestinar": 0.00 }]
```
- `valorEmAberto`: **número pronto** para o "Valor a pagar" e para o selo; o front não recalcula.
  - com acerto confirmado: saldo dos títulos ativos do pré-acerto e do acerto + parte do `valorAcerto` ainda sem título (sem título algum = `valorAcerto`); nunca negativo;
  - sem acerto confirmado: saldo dos títulos do pré-acerto ou, sem título, `valorPreAcerto`.
- `acertoConfirmado`, `acertoId`, `valorAcerto`: `false`, `null` e 0 sem acerto confirmado.
- `valorExcedenteADestinar`: soma dos excedentes em situação `A_DESTINAR` (não cancelados) do pré-acerto e do acerto da consignação (a mesma origem de `excedentesPreAcerto` + `excedenteAcerto` do resumo financeiro); 0 se não houver, e 0 para consignação cancelada, inexistente ou sem pré-acerto/acerto.
- `valorPreAcerto`: valor a pagar do pré-acerto (produtos − comissão). `preAcertoId` é `null` sem pré-acerto (pode haver acerto mesmo assim).
- `possuiTitulo`, `valorAbatido` (principal quitado, inclusive crédito) e `saldoEmAberto` consideram os títulos ativos do pré-acerto e, com acerto confirmado, também os do acerto.
- Consignação inexistente ou cancelada: ids `null`, valores 0 e flags `false`.
- Selo: mostrar a linha quando houver `preAcertoId` ou `acertoConfirmado`; `valorEmAberto` = 0 → "Recebido" (sem acerto, ocultar se `valorAbatido` também for 0); `valorAbatido` > 0 → "Pago parcialmente"; senão "Em aberto".

Erros: 400 "Informe as consignações.", "A lista de consignações contém um identificador inválido.", "Informe no máximo 500 consignações por vez."

## 7) Card "Valores" do detalhe
| item | Receber (`GET /contas-receber/{id}`) | Pagar (`GET /contas-pagar/{id}`) |
|---|---|---|
| principal do título | `valor` | `valor` |
| Juros | `totalJuros + jurosPrevistoRestante` | idem |
| Multa | `totalMulta + multaPrevistaRestante` | idem |
| Descontos | `totalDesconto + descontoPrevistoRestante` | idem |
| Valor a pagar | `valor + Juros + Multa − Descontos` | idem |
| Valor pago | `totalPago` (inclui crédito; sem a taxa do link) | `totalPago` (**novo**) |
| Valor em aberto | `totalPrevisto` (cancelado: "—") | idem |

Em Pagar, `valorPago` continua sendo **só o principal**; foram incluídos no detalhe `totalPago`, `totalPrincipal`, `totalJuros`, `totalMulta` e `totalDesconto` (pagamentos não estornados).

`Valor a pagar = Valor pago + Valor em aberto` fecha, exceto:
- **excedente do pré-acerto:** `totalPago` inclui o valor pago a mais. A diferença é a soma de `recebimentos[].valorExcedente` dos recebimentos não estornados (mostrar em nota);
- **cancelado:** não há valor em aberto.

Documento de origem (`consignacao`): `valorVendido`, `valorComissao` e `valorAPagar` (= vendido − comissão, nunca negativo). O pré-acerto e o acerto têm um único campo de desconto, que **é** a comissão: não existe um "desconto do documento" separado.

## 8) Coluna "Em aberto" no bloco financeiro do documento
`GET /pre-acertos-consignacao/{id}/financeiro` e `GET /acertos-consignacao/{id}/financeiro` (e o `resumo` devolvido na geração de títulos): cada item de `titulos` e de `titulosConsignacao` traz `valorEmAberto` = saldo + juros e multa restantes − desconto restante (o mesmo `totalPrevisto` do detalhe do título). Cancelado ou quitado: 0.
`totalConsignacao.emAberto` não muda (continua só o principal).

## 9) Planejador de Rotas: "Valor a pagar" digitado à mão
Cada cliente da rota ganha `valorAPagarManual` (boolean) no request (`POST/PUT` da rota) e na resposta, ao lado de `valorAPagar`. Migration **V90**; rotas existentes = `false`.
Ausente ou `null` no request = `false`: como o `valorAPagar`, o corpo substitui o que está gravado, então envie sempre. Não há duplicação/importação de rota no backend; na importação feita pela tela, envie `false`.

## 10) Com acerto confirmado, o título novo nasce do acerto
Com acerto **confirmado** na consignação:
- `GET /pre-acertos-consignacao/{id}/financeiro`: `podeGerar: false` e `motivoBloqueio` (prevalece sobre os demais motivos):
  - acerto com valor a receber: "O acerto já foi confirmado. Gere o título pelo acerto.";
  - acerto de **valor zero** (nada a titular): "O acerto já foi confirmado e não possui valor a receber." (o front não precisa saber o valor: basta exibir o `motivoBloqueio`);
- `POST /pre-acertos-consignacao/{id}/titulos`: 400 com a mesma mensagem.

Títulos do pré-acerto já existentes seguem normais (receber, link, crédito, cancelar). Cancelado um deles, o saldo passa a ser titulável pelo acerto (`POST /acertos-consignacao/{id}/titulos`), desde que o acerto ainda não tenha título próprio ativo (regra anterior, sem mudança).

## 11) Excedentes pendentes do pré-acerto no resumo do acerto
`GET /acertos-consignacao/{id}/financeiro` passa a preencher `excedentesPreAcerto` (mesmo formato do resumo do pré-acerto: `id`, `valor`, `situacao`, `destino`, `criadoEm`, `origem`) com os excedentes dos títulos do pré-acerto **da mesma consignação**, sem os cancelados (antes vinha sempre `[]` no acerto). `excedenteAcerto` continua sendo o excedente do próprio acerto.
- Ações: as mesmas, por id do excedente, a partir de qualquer tela: `POST /excedentes-acerto/{id}/destinar` e `/desfazer-destino` (`CREDITO_CLIENTE_GERENCIAR`). Nada muda nas rotas nem nas permissões.
- `aviso`: com excedente `A_DESTINAR` do pré-acerto, o resumo do acerto traz "O pré-acerto possui excedente a destinar de R$ X: gere crédito ou devolução." (se o próprio acerto também tiver excedente a destinar, prevalece o aviso do acerto).
