# Indicadores de consignação: "Dados gerais" e "Inadimplência"

Base: `/indicadores-consignacao`. Permissão: `INDICADOR_CONSIGNACAO_VISUALIZAR` (módulo Indicadores). Todos os endpoints abaixo aceitam os mesmos filtros: `inicio`, `fim` (AAAA-MM-DD; padrão: últimos 12 meses), `clienteId`, `cidadeId`, `rotaId`. Erros no padrão `menssage`.

## O que muda (atenção)

1. `GET /resumo` **não devolve mais** `inadimplencia`. O front precisa remover o cartão, o gráfico de faixas de "Dados gerais" que lia esse campo e a tabela "Inadimplência por faixa"; a aba Inadimplência passa a usar `GET /inadimplencia`.
2. Regra de quem entra nas médias (resumo, ranking, evolução, concentração, produtos e categorias): **só acerto confirmado e PAGO, de consignação não cancelada**: há ao menos um título não cancelado (do acerto ou do pré-acerto da mesma consignação) e nenhum deles está fora de CANCELADO/RECEBIDO. Pagamento parcial e em aberto ficam fora. Zerado pago entra; sem nenhum título fica fora. Os textos de ajuda "confirmados e pagos" continuam válidos.
3. `GET /evolucao-mensal` e `GET /ranking-clientes` mantêm o contrato (inclusive `inadimplenciaValor`, por vencimento/posição de hoje). Em "Dados gerais", retirar a série "Inadimplência" do gráfico de evolução.

A data de referência do período é a data do acerto da consignação (na falta dela, a criação do acerto).

## GET /consignacoes (tabela de "Dados gerais")

Parâmetros extras: `pagina` (padrão 0), `tamanho` (padrão 20, de 1 a 100). Ordem: data do acerto decrescente. `totalElementos` é igual a `resumo.vendas.base.acertos`.

```json
{
  "itens": [{ "consignacaoId": 120, "acertoId": 98, "dataAcerto": "2026-12-10", "clienteId": "00000000-0000-0000-0000-000000000001", "clienteCodigo": "C0001",
              "clienteNome": "CLIENTE EXEMPLO", "valorVendido": 1000.00, "valorComissao": 300.00, "valorPago": 700.00 }],
  "pagina": 0, "tamanho": 20, "totalElementos": 1, "totalPaginas": 1
}
```

`consignacaoId` é o código da consignação. Aqui `valorPago` = vendido − comissão (não é o dinheiro recebido). Erros 400: "A página informada é inválida.", "O limite deve estar entre 1 e 100."

## GET /inadimplencia

Considera os acertos do período (data do acerto) com título **vencido até hoje e com saldo**, do acerto ou do pré-acerto.

| Campo | Definição |
|---|---|
| `valorVendidoComInadimplencia` | soma do valor vendido desses acertos |
| `valorEmAberto` | saldo vencido (valor − recebido) |
| `valorPago` | por acerto, vendido − saldo vencido (nunca abaixo de 0). Comissão e parcelas a vencer contam como "não inadimplentes" |
| `indicePercentual` | (1 − valorPago ÷ valorVendidoComInadimplencia) × 100, 1 casa; `null` sem valor vendido (mostrar "—") |
| `faixas` | 1-30, 31-60, >60 dias, só dos títulos acima (soma = `valorEmAberto`) |
| `clientes` | um por cliente, ordenados por `valorEmAberto` decrescente |
| `titulosSemAcerto` | dívida vencida de consignações ainda sem acerto confirmado (só pré-acerto), período pela data do pré-acerto. **Não entra** nos demais números; mostrar como aviso quando houver |

```json
{
  "periodo": { "inicio": "2026-01-01", "fim": "2026-12-22" },
  "valorVendidoComInadimplencia": 1000.00, "valorPago": 800.00, "valorEmAberto": 200.00, "indicePercentual": 20.0,
  "quantidadeTitulos": 1,
  "faixas": [{ "faixa": "1-30", "valor": 200.00, "quantidade": 1 }, { "faixa": "31-60", "valor": 0.00, "quantidade": 0 }, { "faixa": ">60", "valor": 0.00, "quantidade": 0 }],
  "clientes": [{ "clienteId": "00000000-0000-0000-0000-000000000001", "clienteCodigo": "C0001", "clienteNome": "CLIENTE EXEMPLO", "titulosVencidos": 1,
                 "valorVendido": 1000.00, "valorPago": 800.00, "valorEmAberto": 200.00, "indicePercentual": 20.0, "maiorAtrasoDias": 12 }],
  "titulosSemAcerto": { "quantidadeTitulos": 0, "valorEmAberto": 0.00 },
  "base": { "acertos": 1 }
}
```

O bloco "Inadimplência por faixa" não tinha endpoint próprio (usava o `resumo`); nada a remover no backend além do campo.
