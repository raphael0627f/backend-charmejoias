# Configuração por empresa (Etapa 1) — contrato para o Frontend

A instalação deixa de ter nome, marca, módulos e padrões fixos no código. Tudo vem de `app.*` em `application.properties` (ou das variáveis de ambiente), com os valores atuais da Charme como padrão. Nada muda para a Charme.

## Endpoint público (sem login, somente leitura)

`GET /configuracao-empresa` (pelo proxy do Next: `/backend/configuracao-empresa`)

> Atenção: a rota **não tem prefixo `/api`** (regra do projeto: o proxy `/backend/*` já faz esse papel). Por isso `logoUrl` e `iconeUrl` vêm relativos à raiz da API: o front deve prefixá-los com `/backend` ao usar em `<img>`.

```json
{
  "empresa": { "nome": "Charme Joias", "nomeCurto": "Charme", "segmento": "semijoias" },
  "marca": { "corPrimaria": "#d4af37", "tituloAba": "ERP Manager", "descricao": "Gestão de consignações, pedidos e acertos",
             "logoUrl": "/configuracao-empresa/logo", "iconeUrl": "/configuracao-empresa/icone",
             "faviconUrl": "/configuracao-empresa/favicon", "corPrimariaEscura": "#7A5C00", "corSecundaria": null },
  "modulos": { "pedidos": true, "agenda": true, "planejadorRota": true, "fluxoCaixa": true, "financeiro": true, "infinitepay": true,
               "notaFiscal": true, "spc": true, "montagem": true, "mostruario": true, "indicadores": true, "backup": true },
  "regras": { "ncmPadrao": "71171900", "unidadePadrao": "", "referenciaObrigatoriaEmVariavel": true },
  "impressosConsignacao": [ { "tipo": "PADRAO", "rotulo": "Charme Jóias" }, { "tipo": "JOIAS", "rotulo": "Beijo Semi-Joias" } ]
}
```
- `GET /configuracao-empresa/logo` e `/configuracao-empresa/icone`: imagem (PNG por padrão), públicas, cache de 10 min; 404 se a imagem configurada não existir.
- Só o `GET` da configuração e das duas imagens é público; qualquer outro método ou rota (inclusive `/links`) exige login. Nenhum segredo, e-mail ou dado pessoal é exposto (os arquivos de cabeçalho/rodapé dos impressos ficam só no servidor).
- `impressosConsignacao`: mesma ordem e rótulos dos botões atuais; `tipo` é o valor do parâmetro `tipo` de `GET /consignacoes/{id}/relatorio` (`PADRAO` ou `JOIAS`).
- **`links` não faz parte da resposta pública** (as URLs são internas da empresa). A lista da página `/links` vem de `GET /configuracao-empresa/links` (pelo proxy: `/backend/configuracao-empresa/links`), que **exige login** (qualquer usuário autenticado; sem login = 401). Resposta: `[ { "rotulo": "Encomendas", "url": "https://..." } ]`, somente os links cadastrados pela tela (ver o doc de links).
- `regras.ncmPadrao` substitui o `NCM_PADRAO = "71171900"` fixo do front. `unidadePadrao` vem **vazia** (`""`) na Charme: sem unidade padrão, o campo não é preenchido. `referenciaObrigatoriaEmVariavel` é `true` na Charme (hoje a referência já é obrigatória na variação); nesta etapa é só o valor exposto, o front é quem aplica.

## Módulos

Os 12 módulos correspondem às rotas: `pedidos` (/pedidos), `agenda` (/agenda/*), `planejadorRota` (/planejador-rotas), `fluxoCaixa` (/fluxo-caixa), `financeiro` (contas a receber/pagar, bancos, categorias, centros de custo, formas de pagamento, movimentações, excedentes, crédito do cliente, títulos de consignação), `infinitepay` (/infinitepay e links de pagamento), `notaFiscal` (/notas-fiscais, /cfop, /csosn), `spc` (/spc), `montagem` (/montagens), `mostruario` (/mostruarios), `indicadores` (/indicadores-consignacao), `backup` (/backups).

Módulo desligado (`app.modulos.<chave-em-kebab>=false`, por exemplo `app.modulos.planejador-rota`, ou a variável `APP_MODULOS_PLANEJADOR_ROTA`): as rotas respondem **404** com a mensagem genérica "Recurso não encontrado." (sem revelar que o módulo existe) e os agendadores do módulo (backup, baixa automática da InfinitePay, status das NF-e, recorrência de contas a pagar) não sobem. Todos ligados por padrão.

## Propriedades

`app.empresa.{nome,nome-curto,segmento}`, `app.marca.{cor-primaria,cor-primaria-escura,titulo-aba,descricao,logo,icone,logo-relatorio}`, `app.modulos.*`, `app.regras.{ncm-padrao,unidade-padrao,referencia-obrigatoria-em-variavel}`, `app.impressos.consignacao[n].{tipo,rotulo,cabecalho,rodape,relatorio,relatorio-sem-cliente}`, `app.links[n].{rotulo,url}`. Imagens são recursos do Spring (`classpath:/images/x.png` ou `file:/caminho/x.png`). Fora do contrato público: `cor-primaria-escura` (texto de e-mail) e `logo-relatorio` (PDFs de pedido e montagem).

## O que passou a vir da configuração no servidor
- Impressos da consignação (cabeçalho, rodapé e relatório por tipo), com o mesmo resultado de antes para a Charme.
- Logo dos PDFs de pedido e de montagem (`app.marca.logo-relatorio`).
- E-mails: cor da marca (`cor-primaria`, `cor-primaria-escura`) e nome da empresa quando não há cadastro de empresa (`app.empresa.nome`).
- Relatórios da etiqueta de produto: ver a seção "Etiquetas por empresa (Etapa 2B)" (substitui `app.impressos.etiqueta.*`).

## Regras de consignação e acerto (Etapa 2A)

Quatro chaves novas em `regras` (padrão = comportamento atual da Charme):

| Chave (JSON) | Propriedade | Padrão | Efeito quando diferente do padrão |
|---|---|---|---|
| `datasConsignacaoObrigatorias` | `app.regras.datas-consignacao-obrigatorias` | `true` | `false`: data de entrega, de pré-acerto e de acerto da consignação deixam de ser obrigatórias |
| `mostrarDataPreAcertoNaConsignacao` | `app.regras.mostrar-data-pre-acerto-na-consignacao` | `true` | `false`: o campo data de pré-acerto some do formulário da consignação |
| `mostrarPreAcertoNoAcerto` | `app.regras.mostrar-pre-acerto-no-acerto` | `true` | `false`: o campo/seleção de pré-acerto some do formulário do acerto |
| `impressoMostraDataCriacao` | `app.regras.impresso-mostra-data-criacao` | `false` | `true`: o impresso da consignação traz a data de criação em ddMMyy |

- **O backend continua permissivo nos dois casos** (decisão do Maestro): ele sempre aceitou a consignação sem as três datas (campos opcionais no DTO e colunas nulas desde a V12). Com `datasConsignacaoObrigatorias=true` quem exige as datas é o formulário do front; não há migration nem validação nova na API.
- O que depende dessas datas já tolera a ausência: listagens e filtros por data (linhas sem data simplesmente não casam), situação financeira do cliente (usa a data de criação quando falta a entrega), títulos a receber (vencimento vem do lançamento, não da consignação), agenda, montagem e planejador (usam datas próprias). Uma consignação sem data de entrega não é encontrada pela busca automática de consignações da montagem por data de entrega.
- Impresso: sem data, os campos "Data de Entrega", pré-acerto e acerto saem em branco (antes saía o texto "null"). A data de criação (ddMMyy) aparece no rodapé, entre o KIT e a descrição, só com a regra ligada e nos impressos do tipo `PADRAO`; os relatórios da Charme tolerando a ausência do parâmetro `MOSTRA_DATA_CRIACAO`.
- Perfil de exemplo `application-beijo.properties` (cor `#ff0a5e`, nome "Beijo", `ncm-padrao=00000000`, `unidade-padrao=UN`, `referencia-obrigatoria-em-variavel=true` e regras: datas obrigatórias `true`, data de pré-acerto visível na consignação `true`, pré-acerto no acerto `true`, data de criação no impresso `true`; as regras `datasConsignacaoObrigatorias=false` e `mostrarPreAcertoNoAcerto=false` seguem suportadas por propriedade, mas a Beijo não as usa): `-Dspring-boot.run.profiles=dev,beijo`. Nunca ativar na produção da Charme.

## Etiquetas por empresa (Etapa 2B)

`GET /configuracao-empresa` (público) ganhou o objeto `etiquetas`:

```json
"etiquetas": {
  "modeloPadrao": "ANEL",
  "modelos": [
    { "id": "BRINCO", "rotulo": "Brinco", "usaTamanho": false },
    { "id": "ANEL",   "rotulo": "Anel",   "usaTamanho": false }
  ]
}
```

(valores acima = Charme; o nome do relatório e as imagens ficam só no backend). Perfil `beijo`: seis modelos (`ANEL`, `BRINCO`, `ROUPA1` Lingerie 35x60 (com tamanho), `PIMACO`, `COSMETICO1` Geral, `COSMETICO2` Geral 2), padrão `COSMETICO1`.

`POST /etiquetas/produtos` (corpo `EtiquetaRequestDTO`):

| Campo | Observação |
|---|---|
| `modelo` | NOVO. Id de um modelo de `etiquetas.modelos`. Tem prioridade sobre `impressora`. |
| `impressora` | LEGADO, mantido: `TINTA` = modelo Brinco; `TERMICA`/`LASER` = Anel (`app.etiquetas.modelo-legado-tinta` / `modelo-legado-padrao`). Sem `modelo` nem `impressora` usa `modeloPadrao`. |
| `produtos[].tamanho` | NOVO, opcional. Impresso em MAIÚSCULAS e somente nos modelos com `usaTamanho=true`; nos demais é ignorado. |

Erro: `modelo` desconhecido responde 400 com `menssage` = "Modelo de etiqueta não configurado: <id>.".

Propriedades (`app.etiquetas.*`): `modelo-padrao`, `modelo-legado-tinta`, `modelo-legado-padrao` e `modelos[n].{id,rotulo,relatorio,usa-tamanho,logo,rodape,instagram}`; `relatorio` é um `.jasper` em `/reports/etiqueta/`; `logo`, `rodape` e `instagram` são nomes de imagem em `/images/` enviados como parâmetros LOGO, RODAPE e INSTAGRAM (em branco = não enviado; a Charme não envia nenhum, como antes).

Observações:
- Fonte Comic Sans MS: NÃO fica no repositório (fonte proprietária da Microsoft). Fica numa pasta do servidor, configurada em `app.storage.fontes-path` (variável `FONTES_PATH`, padrão `../fontes`), com quatro arquivos: `ComicSansMS.ttf`, `ComicSansMS-Bold.ttf`, `ComicSansMS-Italic.ttf` e `ComicSansMS-BoldItalic.ttf` (no Windows: `comic.ttf`, `comicbd.ttf`, `comici.ttf` e `comicz.ttf`, renomeados). O backend a registra no JasperReports ao subir (`FontesRelatorio`). Sem a pasta o sistema sobe normalmente (aviso no log) e somente o relatório Roupa1Beijo (Lingerie da Beijo) sai com fonte alternativa (Helvetica); os demais relatórios e a Charme não são afetados. A fonte e o relatório Roupa1Beijo são só da Beijo e não devem ir para outras empresas; para distribuir a terceiros é preciso licença ou a alternativa livre Comic Neue.
- O Lingerie da Beijo usa `relEtiquetaProdutoRoupa1Beijo.jasper` (`usaTamanho=true`, Comic Sans, logo, rodapé e Instagram); `RelEtiquetaTermica35x60` segue no projeto sem uso no perfil. O modelo "Roupa 50x70" da Beijo aponta para um relatório que nunca existiu no repositório deles e NÃO foi trazido.
- Nova regra em `regras`: `etiquetaImprimeReferencia` (`app.regras.etiqueta-imprime-referencia`, padrão `false`): `true` imprime a referência do produto (sem variação) no lugar do SKU no texto da etiqueta; o código de barras continua sendo o SKU. Ligada no perfil beijo. O front não precisa agir (a troca acontece no PDF).
- Pendência de negócio: o rótulo do item no formulário de etiquetas usa `valor` da variação na Charme e `nome` na Beijo; é só texto do front (o PDF não imprime nome de variação).

## Impressos da consignação da Beijo (Etapa 2C)

Sem mudança de contrato: `impressosConsignacao` continua uma lista `{tipo, rotulo}` e o enum de tipos continua `PADRAO` e `JOIAS`. O perfil `beijo` substitui a lista inteira da Charme por: `PADRAO` = "Sex Shop" (relatórios `relConsigSexShop` / `relConsigNovoSexShop`) e `JOIAS` = "Semi Joias" (`relConsigSemiJoias` / `relConsigNovoSemiJoias`), nessa ordem; nenhuma entrada da Charme sobra. A Charme segue com "Charme Jóias" e "Beijo Semi-Joias".

- Imagens de cabeçalho e rodapé (`cabecalhoSexShop.png`, `rodapeSexShop.png`, `cabecalhoSemiJoias.png`, `rodapeSemiJoias.png`) NÃO ficam no repositório: ficam na pasta do servidor `app.storage.relatorio-path` (`LOGO_RELATORIO_PATH`), como as da Charme.
- Imagem ausente: o impresso responde 400 com `menssage` = "Imagem do impresso não encontrada na pasta de relatórios do servidor: <arquivo>." (antes saía um erro genérico). Só esse impresso falha; o restante do sistema não é afetado.
- Data de criação (ddMMyy): o impresso Sex Shop a mostra na linha do KIT somente com `regras.impressoMostraDataCriacao=true` (nunca imprime "null"); o Semi Joias nunca a mostra, como na Beijo.
- Campos ausentes (telefone, celular, complemento, bairro, número, código do cliente, categoria, data de acerto/entrega etc.) deixam de sair como "null" nos impressos da consignação (Charme, Sex Shop, Semi Joias), no kit da montagem e nos pedidos: o campo some junto com o separador/rótulo; com tudo preenchido o texto é idêntico ao de antes. Sem mudança de contrato.


## Etapa 2D: produtos extras

Itens "extras" são produtos que entram na consignação, no pré-acerto e no acerto **fora da lista normal**, marcados como `extra`. Só existem quando a regra está ligada.

### Regra

`GET /configuracao-empresa` → `regras.permitirProdutosExtras` (boolean). Propriedade `app.regras.permitir-produtos-extras` (variável `APP_REGRAS_PERMITIR_PRODUTOS_EXTRAS`), padrão `false` (Charme); `true` no perfil `beijo`. Com `false` o formulário não deve oferecer o campo de extras.

### Consignação (`POST /consignacoes`, `PUT /consignacoes`, `GET /consignacoes/{id}`)

- Request: `produtos` (itens normais, como antes) e `produtosExtras` (lista **opcional**, mesmo DTO de item: `produtoId`, `produtoVariacaoId`, `quantidade`, `preco`).
- Response: `produtos` traz **somente os normais**; `produtosExtras` traz os extras (lista vazia quando não há; nunca ausente). Cada item ganha `extra` (boolean).
- No `PUT`, normais e extras são sincronizados separadamente: o mesmo produto pode existir como normal e como extra ao mesmo tempo; incluir, alterar ou remover extras não mexe nos normais e vice-versa. Um item some quando sai da lista em que estava.
- Totais (`quantidadeTotal`, `valorTotal`, `quantidadePorCategoria`, resumos) **já incluem os extras**; o front não deve somá-los de novo.

### Pré-acerto (`/pre-acertos-consignacao`) e acerto (`/acertos-consignacao`)

- Uma única lista `produtos`, com o boolean `extra` em cada item, no request e na resposta (padrão `false`).
- Casamento de itens (com a consignação, entre request e registro gravado) respeita `extra`: normal e extra do mesmo produto são itens distintos.
- Pré-acerto: o preço de um item vem da linha da consignação com a mesma marca `extra`; sem linha correspondente, `preco` é obrigatório (como já era).
- Acerto: `produtos` são os itens **devolvidos**; devolver um extra exige que o extra exista na consignação (`extra: true`) e a quantidade não pode passar da do extra. `GET /acertos-consignacao/{id}/produtos-vendidos` ganha `extra` em cada linha.
- Totais do acerto (`quantidadeProdutosAcertados`, `quantidadeProdutosDevolvidos`, `valorTotalProdutosAcertados`, `valorTotalComDesconto`) incluem os extras. Desconto, título a receber e excedente derivam desses totais, portanto contam os extras.

### Erro com a regra desligada

Qualquer requisição com `produtosExtras` não vazio (consignação) ou com item `extra: true` (pré-acerto, acerto) responde `400` com `menssage`: "Produtos extras não estão habilitados para esta empresa." Listas vazias/ausentes e `extra: false` continuam aceitos. As respostas não mudam além do novo campo `extra: false` e de `produtosExtras: []`.

### Impressos

Na consignação os extras saem **ao final** do impresso, num grupo próprio "Extras" e com a marca "(Extra)" depois do nome. Vale para todos os modelos (Sex Shop, Semi Joias, Charme); sem extras o impresso é idêntico ao de antes.

Exceção conhecida: o impresso JOIAS (Semi Joias) mostra apenas o SKU do produto e não tem coluna de nome, então ali o extra aparece só pelo grupo "Extras" (sem a marca "(Extra)"). Isso é intencional.

Cliente sem CPF ou sem identidade: o impresso padrão (Sex Shop) deixa o campo em branco em vez de imprimir "null"; preenchidos, os textos são idênticos aos de antes.

### Banco

Migration `V94` (idempotente, `ADD COLUMN IF NOT EXISTS extra BOOLEAN NOT NULL DEFAULT FALSE`) em `consignacoes_produtos`, `pre_acertos_consignacao_produtos` e `acertos_consignacao_produtos`. Linhas existentes ficam `extra = false`.


## Etapa 2E, Fatia A: módulo Acerto Joias

- Novo módulo `modulos.joias` em `GET /configuracao-empresa` (propriedade `app.modulos.joias`, variável `APP_MODULOS_JOIAS`). Padrão `false`; ligado no perfil `beijo`.
- Com o módulo desligado, todos os endpoints `/acertos-joia/**` respondem `404` genérico ("Recurso não encontrado."), como os demais módulos. O menu e as rotas do front devem ficar ocultos nesse caso (e exigir a permissão `ACERTO_JOIA_GERENCIAR`).
- A listagem e o detalhe do Acerto Joias já devolvem `createdBy`, `updatedBy`, `createdAt` e `updatedAt` (sem mudança de contrato).
- Impresso do Acerto Joias (`GET /acertos-joia/{id}/relatorio` e `/relatorio-final`): a página de cada consignação agora imprime os dados reais (cliente, endereço, produtos, quantidades e valores); antes os campos tinham nomes do sistema legado e saíam vazios. Campos ausentes do cliente saem em branco, nunca "null". Sem mudança de contrato (só o PDF).

## Marca (etapa 2F): campos novos
- `marca.corPrimariaEscura`: variação escura da primária (Charme `#7A5C00`; Beijo `#e8004f`, 4,6:1 sobre branco, enquanto `#ff0a5e` mede 3,8:1). Já usada nos e-mails; o front pode usá-la para fundos de botão e links sobre fundo claro quando atingir 4,5:1, ou calcular o tom legível por conta própria.
- `marca.corSecundaria`: cor secundária **opcional**. É `null` quando a empresa não define (Charme, padrão): o front mantém o visual atual (`--brand-brown` do próprio tema, `#90573f`) e não aplica o degradê do login. Beijo: `#90573f`. Propriedade `app.marca.cor-secundaria` (env `APP_MARCA_COR_SECUNDARIA`).
- `marca.faviconUrl` = `/configuracao-empresa/favicon` (relativo à raiz da API; o front prefixa `/backend`). `GET /configuracao-empresa/favicon` é público, cache de 10 min, com o tipo conforme a extensão do arquivo (`.ico` = `image/x-icon`, `.png` = `image/png`). Padrão da Charme: `classpath:/images/favicon_charme.ico`, o mesmo arquivo `favicon.ico` que o front usava (idêntico byte a byte), portanto a aba da Charme não muda; se `app.marca.favicon` for esvaziado, devolve o ícone da marca (`/icone`).
- Beijo: `app.marca.logo/icone/favicon` apontam para `classpath:/images/logo_marca_beijo.png`, `icone_beijo.png` e `favicon_beijo.png` (copiados do front da Beijo). `app.marca.logo-relatorio` da Beijo = `classpath:/images/logo_beijo.png` (arquivo próprio que já existia e que os impressos de consignação da Beijo já usam); antes, os relatórios de pedido e de montagem da Beijo saíam com o logo da Charme.
