# Ajustes 6.8 — lote 1 — contrato para o front

Branch `feat/ajustes-6-8-lote1`. **Sem migration.** Sem prefixo `/api`. Erros: `RestErrorMenssage` (`menssage`).

## 1) Baixar XML da nota fiscal (o navegador abria em vez de baixar)
Causa: `GET /notas-fiscais/{id}/xml` e `/{id}/xml-correcao` respondiam `application/xml` **sem** `Content-Disposition`, então o navegador exibia o XML.
Correção no backend (as três rotas de XML): `GET /notas-fiscais/{id}/xml`, `GET /notas-fiscais/{id}/xml-correcao` e `GET /notas-fiscais/xmls/{nomeArquivo}` agora respondem:
```
Content-Type: application/xml
Content-Disposition: attachment; filename="<nome>.xml"
X-Content-Type-Options: nosniff
```
Nome do arquivo: `<chave de acesso>.xml`; sem chave, `nfe-<serie>-<numero>.xml`; sem número, `nfe-<id>.xml`; correção: `<chave>-correcao.xml`; na tela de XMLs, o próprio nome do arquivo. O nome é sanitizado (só letras, números, `.`, `-`, `_`).
**O que o front faz (Vitral):** as rotas exigem JWT, então o download precisa ser `fetch` com `Authorization` → `blob()` → `<a href=URL.createObjectURL(blob) download="<nome>">` e `click()` (nunca `window.open`/`target=_blank` com a URL, que abre o XML). Se o front já faz assim e ainda abre, o problema era a ausência do header, agora corrigida. O nome vem do header `Content-Disposition` (o backend **não tem CORS próprio**: com o proxy/mesma origem o header é legível; se algum ambiente usar outra origem, expor `Content-Disposition` no proxy ou usar o nome calculado no front: `<chaveAcesso>.xml`, campo já presente no DTO da nota).

## 2) Filtro por cidade em clientes e consignações
Novo parâmetro opcional **`cidadeId`** (Long, id de `GET /cidades`) em:
- `GET /clientes?cidadeId=…`
- `GET /consignacoes?cidadeId=…`

Regra: cidade do **endereço principal** do cliente (comparada pelo código IBGE da cidade). Em consignações, vale a cidade do cliente da consignação (consignação sem cliente não aparece quando o filtro é usado). Combina (AND) com todos os demais filtros, busca e paginação/ordenação; resposta no mesmo formato. `cidadeId` inexistente → 404 "Cidade não encontrada".

## 3) Cidade no combobox de cliente (montagem de mostruário)
O combobox usa `GET /clientes` (`ClienteResponseDTO`). Ganha dois campos, calculados do endereço **principal**:
- `cidadeNome` (string, ex.: "Campinas") e `cidadeUf` (ex.: "SP"); `null` se o cliente não tiver endereço principal com município.
Os demais campos não mudam (a lista `enderecos` completa continua vindo). Sem consulta extra por cliente.

## 4) Colar lista de códigos no pedido
`POST /produtos/resolver-codigos` (mesma permissão da busca de produtos: usuário autenticado).
Request:
```json
{ "codigos": ["0001G", " 789123 ", "ref-9", "0001g"] }
```
Regras: máximo **500** códigos (acima → 400 "Informe no máximo 500 códigos por vez."); lista vazia → 400; espaços removidos, linhas vazias ignoradas, caixa ignorada, **duplicados** colapsados (a primeira ocorrência define a posição). Regra de busca igual à busca exata atual (`/produtos/busca-exata`): primeiro SKU ou código de barras (do produto ou de variação ativa), e, se nada bater, referência; só produtos **ativos**; código exato (sem "contém").
Response (um item por código distinto, na ordem recebida):
```json
{ "resultados": [
  { "codigo": "0001G", "encontrado": true, "produtoVariacaoId": 55, "produto": { ...ProdutoResponseDTO (nome, sku, codigoBarras, referencia, precoVenda, quantidadeEstoque, categoria, ativo, variacoes[]) }, "produtos": [ ...todos os que bateram ] },
  { "codigo": "ref-9", "encontrado": false, "produto": null, "produtoVariacaoId": null, "produtos": [] } ],
  "total": 3, "encontrados": 2, "naoEncontrados": 1 }
```
`produto` = o primeiro; `produtos` traz todos quando o código é ambíguo (ex.: referência repetida) para o front pedir escolha; `produtoVariacaoId` preenchido quando o código bateu no SKU/código de barras de uma variação. Duas consultas no banco no total (não uma por código).
