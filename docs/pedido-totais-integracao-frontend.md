# Totais do pedido sem as unidades canceladas (6.11)

**O contrato não muda** (mesmos endpoints e campos); mudam apenas os valores.

Regra: `quantidadeTotal` e `valorTotal` contam só as unidades **não canceladas** (`quantidade − quantidadeCancelada`). Pedido com status `CANCELADO` continua com os totais originais.

Vale para:
- `GET /pedidos` (listagem): `quantidadeTotal`, `valorTotal`;
- Planejador de Rotas: os mesmos campos nos pedidos da rota (resposta e planilha);
- PDFs de pedidos: separação por grupo e resumo final por cliente (inclusive as colunas de cor); item sem unidade disponível não aparece na separação. O relatório individual já seguia a regra e passa a imprimir as quantidades originais quando o pedido está `CANCELADO`.

Não mudam: `itensCount` (número de linhas, incluídas as totalmente canceladas) e os itens do detalhe do pedido, que continuam trazendo `quantidade` e `quantidadeCancelada`. Total calculado na tela a partir dos itens deve aplicar a mesma regra.
