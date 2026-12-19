# Itens de documento por produto (joia vira produto de classe JOIA) - contrato para o frontend

Etapa 2E, fatia C. **Contrato com mudança incompatível**: backend e frontend devem ser publicados juntos (o `joia_id` deixa de existir no banco). A tabela `joias` e as rotas `/joias` continuam existindo nesta fatia (não são usadas pelos documentos); a rota saiu na fatia D e as tabelas na V99 (etapa 2G).

## 1. Regra geral
Todo item de pedido (exceto item avulso), consignação, pré-acerto e acerto é um **produto** (`produtoId`, mais `produtoVariacaoId` quando houver). Não existe mais `joiaId`.
A classe do produto precisa casar com o `tipo` do documento (`TipoItem`):
- tipo `JOIA` exige produto de classe `JOIA`;
- tipo `PRODUTO` exige produto de classe `PRODUTO`.
Pré-acerto e acerto usam o `tipo` da consignação de origem. Quando não casar, a resposta é **400** com a `menssage`:
`O produto {sku} é da classe {classe} e não pode ser usado em {um pedido|uma consignação|um pré-acerto|um acerto} do tipo {tipo}.`
Exemplo literal: `O produto 0001J é da classe JOIA e não pode ser usado em uma consignação do tipo PRODUTO.` (HTTP **400 Bad Request**, corpo `RestErrorMenssage`: `{"menssage": "...", "status": "400 BAD_REQUEST", "path": ..., "timestamp": ...}`; `{classe}` e `{tipo}` saem como `PRODUTO` ou `JOIA`).

## 2. Requests (campo `joiaId` REMOVIDO)
Se um cliente antigo ainda enviar `joiaId`, o campo é ignorado e o item chega sem produto (400 "Informe o produto ...").
- `PedidoProdutoRequestDTO`: `id?, descricao?, variacao?, quantidade, preco, produtoId?, produtoVariacaoId?, grupoId?` (sem `joiaId`). Item avulso = sem `produtoId` (somente tipo PRODUTO; pedido do tipo JOIA continua sem item avulso).
- `ConsignacaoProdutoRequestDTO`: `produtoId, produtoVariacaoId?, quantidade, preco`.
- `PreAcertoConsignacaoProdutoRequestDTO`: `produtoId, produtoVariacaoId?, extra, quantidade, preco?`.
- `AcertoConsignacaoProdutoRequestDTO`: `produtoId, produtoVariacaoId?, extra, quantidade`.
- Produto de classe JOIA pode ter variações (como qualquer produto); a regra antiga "joia não aceita variação" deixa de existir. Se o produto é variável, `produtoVariacaoId` é obrigatório (regra de produto, igual para as duas classes).
- Mensagens de item: "Informe o produto para ... do tipo JOIA/PRODUTO." (substitui "Informe a joia ...").

## 3. Responses (REMOVIDOS: `joiaId`, `joiaCodigo`, `joiaNome`, objeto `joia`)
- Pedido (`PedidoProdutoResponseDTO`): sem `joiaId/joiaCodigo/joiaNome`; para item de joia `produtoId/produtoCodigo/produtoNome/referencia/categoriaNome/grupoNome/codigoBarras` vêm do produto.
- Consignação, pré-acerto, acerto (`...ProdutoResponseDTO`): sem o objeto `joia`; o item de joia traz `produto` (com `classe`) e `produtoVariacao`.
- `ProdutoVendidoDTO` (acerto): sem `joia`; `produto` (com `classe`), `produtoVariacao`, `quantidade`, `preco`, `valorTotal`, `extra`.
- `produto.classe` (`PRODUTO|JOIA`) já existe desde a fatia B e é devolvido em todo produto embutido.

## 4. Busca/seleção de item
`GET /produtos/busca-exata?termo=&classe=` e `POST /produtos/resolver-codigos` (campo `classe`) e `GET /produtos?classe=`: o front envia a classe conforme o `tipo` do documento (JOIA -> `JOIA`). Com o módulo `joias` desligado, `classe=JOIA` responde 400 (fatia B).

## 5. Etiquetas
`EtiquetaRequestDTO.tipo` fica opcional e **ignorado**: joia usa o fluxo de produto (`produtoId` e, se houver, `produtoVariacaoId`; a etiqueta mostra nome, SKU e preço do produto). Etiqueta de joia migrada sai com o SKU (antigo `codigo`); na Beijo, por regra da empresa (`etiqueta-imprime-referencia`), a etiqueta imprime a **referência** no lugar do SKU, o que é o esperado.

## 5.1. Campo `tipo` nas listagens (correção da QA)
`GET /consignacoes` (`ConsignacaoResumoDTO`) agora devolve `tipo` (`PRODUTO|JOIA`), logo após `descricao`; a tela Novo acerto joia pode filtrar `tipo === 'JOIA'`. Pelo mesmo motivo, `GET /pre-acertos-consignacao` e `GET /acertos-consignacao` (resumos) passam a devolver `tipo`, o da consignação de origem. `GET /consignacoes` ganhou o filtro opcional **`tipo=PRODUTO|JOIA`** (ausente = sem filtro, comportamento anterior; valor inválido = 400). Combina com os demais filtros e com a paginação (`page`, `size`, `sort`); o `totalElements` já vem filtrado. A tela Novo acerto joia deve chamar `GET /consignacoes?tipo=JOIA&...` em vez de filtrar no cliente.

**Módulo `joias` desligado:** a API ainda aceita documento (pedido/consignação) de tipo JOIA com produto de classe JOIA, para não quebrar consignação JOIA legada; o módulo só controla o cadastro de produto de classe JOIA e o Acerto Joias.

## 6. Sem mudança de contrato
Indicadores de consignação (o tipo do item passa a vir da classe do produto, mesmos campos), impressos (consignação, pedido, acerto joia: mesmo layout; ordenação e dados por produto/SKU), extras (2D), montagem, `/acertos-joia`.

## 7. Banco (V97 e V98, idempotentes)
V97: cada joia vira produto de classe JOIA com o **mesmo id** (`codigo`->`sku`, tipo SIMPLES, estoque 0), `joias_grupos`->`produtos_grupos`; trava se alguma joia ficar sem produto. V98: nos itens, `produto_id = joia_id`, removem-se os checks, as FKs e a coluna `joia_id`; `consignacoes_produtos.produto_id` passa a NOT NULL; trava se algum item de joia ficar sem produto. **Backup do banco antes do deploy é obrigatório** (DROP COLUMN irreversível). As tabelas `joias` e `joias_grupos` são removidas depois, pela V99 (etapa 2G), que aborta se existir joia sem produto de mesmo id.

## 8. Respostas às perguntas do Vitral
- **(a) Itens antigos de joia**: depois do V97/V98 voltam com `produto.id` = id da antiga joia, `produto.classe = "JOIA"` e `produtoVariacao = null` (`produtoVariacaoId` nulo; as joias migradas são produtos SIMPLES, sem variação). `produto.sku` = antigo código da joia; `produto.codigoBarras` fica nulo até a joia ser editada (a etiqueta usa o SKU). Preço, quantidade e `extra` do item não mudam.
- **(b) Mensagem e status**: ver a seção 1 (400, texto literal, formato `menssage`).
- **Pedido tipo JOIA**: a tela fica para a fatia D, mas o backend já aceita pedido tipo JOIA com itens de produto de classe JOIA e valida a classe (mesma regra e mesma mensagem). Pedido tipo JOIA continua sem item avulso.
- **(c) Dados sintéticos de teste** (mantidos na instância `dev,beijo`, porta 8081): ver a seção 9, preenchida quando o backend estiver no ar.

## 9. Dados sintéticos de teste (instância `dev,beijo`, porta 8081; banco de dev local, mantidos)
Login local de desenvolvimento. Todos os dados são sintéticos.
- Cliente: `c0000000-0000-0000-0000-0000000000c1` ("Cliente sintetico 2E-C"); mostruário id 1.
- Produtos classe JOIA: SKU `ZC01J` (id `f7427cf8-e484-42bd-8749-7ba4533c46cb`), `ZC02J` (id `eb6ac7e6-40c1-41cd-8023-5f61ffe4cc77`) e `ZC03J` (id `4db9f5c0-48fe-47a2-a387-77f3208029ab`, sem código de barras e sem variação = "joia migrada"). Produto classe PRODUTO: `ZC04P` (id `a772cc0a-01b2-4fc5-b137-b5cf2f3690dd`).
- Consignação tipo JOIA 9325 (ZC01J x3 e ZC02J x2, confirmada), com pré-acerto 447 e acerto 378 (devolução de 1 ZC01J). Consignação tipo JOIA 9326 = "antiga migrada" (só ZC03J x4, confirmada).
- Pedido tipo JOIA 473 (ZC02J x2). Pedido PRODUTO 474 com item avulso e consignação PRODUTO 9327 (criados na 8080).
- Erros reais de classe: consignação PRODUTO com ZC01J -> 400 "O produto ZC01J é da classe JOIA e não pode ser usado em uma consignação do tipo PRODUTO."; pedido JOIA com ZC04P -> 400 "...em um pedido do tipo JOIA."
