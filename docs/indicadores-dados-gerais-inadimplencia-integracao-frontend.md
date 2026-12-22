# Indicadores de consignação: "Dados gerais" e "Inadimplência"

Base: `/indicadores-consignacao`. Permissão: `INDICADOR_CONSIGNACAO_VISUALIZAR` (módulo Indicadores). Todos os endpoints abaixo aceitam os mesmos filtros: `inicio`, `fim` (AAAA-MM-DD; padrão: últimos 12 meses), `clienteId`, `cidadeId`, `rotaId`. Erros no padrão `menssage`.

## O que muda (atenção)

1. `GET /resumo` **não devolve mais** `inadimplencia`. O front precisa remover o cartão, o gráfico de faixas de "Dados gerais" que lia esse campo e a tabela "Inadimplência por faixa"; a aba Inadimplência passa a usar `GET /inadimplencia`.
2. Regra de quem entra nas médias (resumo, ranking, evolução, concentração, produtos e categorias): **só acerto confirmado e PAGO, de consignação não cancelada**: há ao menos um título não cancelado (do acerto ou do pré-acerto da mesma consignação) e nenhum deles está fora de CANCELADO/RECEBIDO. Pagamento parcial e em aberto ficam fora. Zerado pago entra; sem nenhum título fica fora. Os textos de ajuda "confirmados e pagos" continuam válidos.
3. `GET /evolucao-mensal` e `GET /ranking-clientes` mantêm o contrato (inclusive `inadimplenciaValor`, por vencimento/posição de hoje). Em "Dados gerais", retirar a série "Inadimplência" do gráfico de evolução.

A data de referência do período é a data do acerto da consignação (na falta dela, a criação do acerto).

## Valor pago (real)

Vale para `resumo.vendas.valorPagoMedioPorAcerto` e `valorPagoMedioPorCliente`, `valorPago` da tabela de consignações e `valorPago` da inadimplência (total e clientes).
É a soma dos recebimentos não estornados (inclusive por crédito do cliente) dos títulos não cancelados do acerto ou do pré-acerto, com juros, multa e desconto, **sem** o excedente (que vira crédito ou devolução) e sem a taxa paga pelo cliente no link. Vendido e comissão não mudam; `valorPago` deixou de ser vendido − comissão, então `vendido − comissão ≠ valorPago` é esperado.

## GET /consignacoes (tabela de "Dados gerais")

Parâmetros extras: `pagina` (padrão 0), `tamanho` (padrão 20, de 1 a 100). Ordem: data do acerto decrescente. `totalElementos` é igual a `resumo.vendas.base.acertos`.

```json
{
  "itens": [{ "consignacaoId": 120, "acertoId": 98, "dataAcerto": "2026-12-10", "clienteId": "00000000-0000-0000-0000-000000000001", "clienteCodigo": "C0001",
              "clienteNome": "CLIENTE EXEMPLO", "valorVendido": 1000.00, "valorComissao": 300.00, "valorPago": 700.00 }],
  "pagina": 0, "tamanho": 20, "totalElementos": 1, "totalPaginas": 1
}
```

`consignacaoId` é o código da consignação. `valorPago` = valor pago real (abaixo). Erros 400: "A página informada é inválida.", "O limite deve estar entre 1 e 100."

## GET /inadimplencia

Filtro pela data do acerto. **Quitado** = acerto pago (mesma regra de Dados gerais). **Inadimplente** = acerto confirmado, consignação não cancelada, com título **vencido até hoje e com saldo** (do acerto ou do pré-acerto). Cada acerto conta uma vez.

| Campo | Definição |
|---|---|
| `valorVendidoComInadimplencia` | vendido dos quitados + vendido dos inadimplentes |
| `valorPago` | valor pago real dos quitados |
| `indicePercentual` | (1 − valorPago ÷ valorVendidoComInadimplencia) × 100, 1 casa; `null` sem valor vendido (mostrar "—"); nunca negativo. A comissão entra na diferença, por definição |
| `valorEmAberto` | saldo vencido (valor − recebido); **não** é a diferença entre os dois valores acima |
| `faixas` | 1-30, 31-60, >60 dias, só dos títulos acima (soma = `valorEmAberto`) |
| `clientes` | só clientes com acerto inadimplente, por `valorEmAberto` decrescente. Na linha: `valorVendido` = vendido dos acertos **inadimplentes** do cliente; `valorPago` = valor pago real dos acertos **quitados** do cliente no período; `indicePercentual` = (1 − valorPago ÷ (vendido inadimplente + vendido quitado do cliente)) × 100, portanto não é calculável só com as colunas da linha. Rótulos sugeridos: "Vendido inadimplente" e "Valor pago" |
| `titulosSemAcerto` | dívida vencida de consignações ainda sem acerto confirmado (só pré-acerto), período pela data do pré-acerto. **Não entra** nos demais números; mostrar como aviso quando houver |

```json
{
  "periodo": { "inicio": "2026-01-01", "fim": "2026-12-22" },
  "valorVendidoComInadimplencia": 5000.00, "valorPago": 4000.00, "valorEmAberto": 200.00, "indicePercentual": 20.0,
  "quantidadeTitulos": 1,
  "faixas": [{ "faixa": "1-30", "valor": 200.00, "quantidade": 1 }, { "faixa": "31-60", "valor": 0.00, "quantidade": 0 }, { "faixa": ">60", "valor": 0.00, "quantidade": 0 }],
  "clientes": [{ "clienteId": "00000000-0000-0000-0000-000000000001", "clienteCodigo": "C0001", "clienteNome": "CLIENTE EXEMPLO", "titulosVencidos": 1,
                 "valorVendido": 1000.00, "valorPago": 3000.00, "valorEmAberto": 200.00, "indicePercentual": 25.0, "maiorAtrasoDias": 12 }],
  "titulosSemAcerto": { "quantidadeTitulos": 0, "valorEmAberto": 0.00 },
  "base": { "acertos": 1 }
}
```

`base.acertos` é a quantidade de acertos inadimplentes.

O bloco "Inadimplência por faixa" não tinha endpoint próprio (usava o `resumo`); nada a remover no backend além do campo.
