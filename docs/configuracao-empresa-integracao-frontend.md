# Configuração por empresa (Etapa 1) — contrato para o Frontend

A instalação deixa de ter nome, marca, módulos e padrões fixos no código. Tudo vem de `app.*` em `application.properties` (ou das variáveis de ambiente), com os valores atuais da Charme como padrão. Nada muda para a Charme.

## Endpoint público (sem login, somente leitura)

`GET /configuracao-empresa` (pelo proxy do Next: `/backend/configuracao-empresa`)

> Atenção: a rota **não tem prefixo `/api`** (regra do projeto: o proxy `/backend/*` já faz esse papel). Por isso `logoUrl` e `iconeUrl` vêm relativos à raiz da API: o front deve prefixá-los com `/backend` ao usar em `<img>`.

```json
{
  "empresa": { "nome": "Charme Joias", "nomeCurto": "Charme", "segmento": "semijoias" },
  "marca": { "corPrimaria": "#d4af37", "tituloAba": "ERP Manager", "descricao": "Gestão de consignações, pedidos e acertos",
             "logoUrl": "/configuracao-empresa/logo", "iconeUrl": "/configuracao-empresa/icone" },
  "modulos": { "pedidos": true, "agenda": true, "planejadorRota": true, "fluxoCaixa": true, "financeiro": true, "infinitepay": true,
               "notaFiscal": true, "spc": true, "montagem": true, "mostruario": true, "indicadores": true, "backup": true },
  "regras": { "ncmPadrao": "71171900", "unidadePadrao": "", "referenciaObrigatoriaEmVariavel": true },
  "impressosConsignacao": [ { "tipo": "PADRAO", "rotulo": "Charme Jóias" }, { "tipo": "JOIAS", "rotulo": "Beijo Semi-Joias" } ]
}
```
- `GET /configuracao-empresa/logo` e `/configuracao-empresa/icone`: imagem (PNG por padrão), públicas, cache de 10 min; 404 se a imagem configurada não existir.
- Só o `GET` da configuração e das duas imagens é público; qualquer outro método ou rota (inclusive `/links`) exige login. Nenhum segredo, e-mail ou dado pessoal é exposto (os arquivos de cabeçalho/rodapé dos impressos ficam só no servidor).
- `impressosConsignacao`: mesma ordem e rótulos dos botões atuais; `tipo` é o valor do parâmetro `tipo` de `GET /consignacoes/{id}/relatorio` (`PADRAO` ou `JOIAS`).
- **`links` não faz parte da resposta pública** (as URLs são internas da empresa). A lista da página `/links` vem de `GET /configuracao-empresa/links` (pelo proxy: `/backend/configuracao-empresa/links`), que **exige login** (qualquer usuário autenticado; sem login = 401). Resposta: `[ { "rotulo": "Encomendas", "url": "https://..." } ]`, com os valores atuais como padrão.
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
- Relatórios da etiqueta de produto: arquivos `.jasper` mapeados em `app.impressos.etiqueta.{tinta,padrao}` (os arquivos mantêm os nomes atuais; renomear fica fora desta etapa).
