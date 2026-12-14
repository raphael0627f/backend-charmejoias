# Fluxo de Caixa: filtro de forma de pagamento — contrato para o front

Branch `feat/fluxo-forma-pagamento` · sem migration · sem prefixo `/api` · erros em `RestErrorMenssage` (`menssage`).

## Parâmetro novo
`formaPagamentoIds` (lista de ids, opcional) em `GET /fluxo-caixa`, `GET /fluxo-caixa/detalhe` e `GET /fluxo-caixa/exportar` (ex.: `?formaPagamentoIds=1&formaPagamentoIds=3`). Lista = formas de pagamento cadastradas. Ids inexistentes não geram erro (resultado vazio), como em `bancoIds`. Combina (E) com banco, categorias, centro de custo, cliente e favorecido; sem o parâmetro nada muda.

## Efeito
- **Realizado** (recebimentos e pagamentos): somente as movimentações pagas/recebidas pelas formas informadas — cartões, série/gráfico, por categoria, por banco, detalhe `REALIZADO` e exportação.
- **Previsto e atrasado** (títulos em aberto não possuem forma de pagamento): **saem do resultado** — valores zerados nos cartões/gráfico/categorias, detalhe `PREVISTO` e `ATRASADO` vazio, exportação sem eles.
- **Saldos** (a movimentação bancária não possui forma): ocultos (`saldosVisiveis=false`) com `saldosIndisponiveisMotivo` = "Os saldos não são exibidos quando há filtro de forma de pagamento, categoria, centro de custo, cliente ou favorecido."
- Resposta de `GET /fluxo-caixa` ganha `abertosOcultosPorForma` (boolean): `true` quando o filtro de forma está ativo — use para exibir a nota (ex.: "Com o filtro de forma de pagamento, os valores previstos e atrasados não são exibidos, pois os títulos em aberto não possuem forma de pagamento.").
- Exportação: a linha de filtros inclui "Formas de pagamento: ..." e o resumo traz a mesma nota.
