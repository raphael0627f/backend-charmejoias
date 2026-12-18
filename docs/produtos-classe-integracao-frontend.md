# Classe do produto (PRODUTO | JOIA) - integração com o frontend

Etapa 2E, fatia B. A classe existe no cadastro de produtos e de variações. Os itens de documento (pedido, consignação, pré-acerto, acerto) NÃO mudam nesta fatia.

## Regras
- `classe` ausente = `PRODUTO`. Com `modulos.joias=false` (padrão) nada muda para quem usa só produtos.
- Com `modulos.joias=false`, qualquer operação com `classe=JOIA` responde **400** com `menssage`: "O cadastro de joias não está habilitado para esta empresa."
- SKU e código de barras são únicos **por classe**: o mesmo SKU pode existir como PRODUTO e como JOIA; repetido dentro da mesma classe responde 409 ("Já existe um produto cadastrado com este SKU: ...").
- A classe de um produto existente **não pode ser trocada**: `PUT /produtos` com classe diferente responde 400 ("Não é permitido alterar a classe de um produto já cadastrado."). Na edição, `classe` ausente mantém a atual.
- A variação sempre tem a classe do produto pai.

## Permissões (escrita)
`POST/PUT/DELETE /produtos`, `PUT /produtos/activate/{id}` e imagens: o endpoint aceita `PRODUTO_GERENCIAR` ou `JOIA_GERENCIAR`; o serviço exige a da classe (JOIA exige `JOIA_GERENCIAR`; PRODUTO exige `PRODUTO_GERENCIAR`), senão 403. Leituras (`GET`) continuam sem exigir permissão de gerência (o front oculta a tela pela permissão e pelo módulo).

## Endpoints (parâmetro `classe` opcional, ausente = PRODUTO)
- `GET /produtos?classe=PRODUTO|JOIA&busca=&ativo=&categoriaId=&fornecedorId=&gruposIds=&page=&size=`
- `GET /produtos/proximo-sku?letra=&classe=` (considera só SKUs da classe)
- `GET /produtos/sku-disponivel?sku=&classe=&ignorarProdutoId=&ignorarProdutoVariacaoId=`
- `GET /produtos/busca-exata?termo=&classe=` (bipagem: só produtos da classe informada)
- `POST /produtos/resolver-codigos` com `classe` opcional no corpo (`{"codigos": [...], "classe": "JOIA"}`)

## DTOs
- `ProdutoRequest.classe` (opcional). `ProdutoResponse.classe` e `classe` em cada item de `variacoes`.

## Banco
V95 (coluna `classe` em `produtos` e `produtos_variacoes`, NOT NULL, default PRODUTO, check, índices) e V96 (unicidade por classe: `uq_produtos_variacoes_classe_sku`, `uq_produtos_classe_codigo_barras`, `uq_produtos_variacoes_classe_codigo_barras`; remove as antigas só depois de criar as novas). Ambas idempotentes.
