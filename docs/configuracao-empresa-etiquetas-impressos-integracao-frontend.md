# Etiquetas e impressos por tela - contrato para o frontend (etapa 2H, fatia F)

A tela escolhe entre os modelos e layouts que **já existem no sistema** (catálogo fechado; nunca um arquivo ou caminho livre). Layout novo, novo modelo de etiqueta ou texto fixo do impresso continuam exigindo desenvolvimento. Textos livres não fazem parte desta fatia.

## Regras gerais
- Permissão: `CONFIGURACAO_EMPRESA_GERENCIAR` (ADMIN) em tudo abaixo (`403` sem ela). O super administrador não tem.
- **Tabelas vazias = vale o arquivo da instalação** (comportamento de sempre, Charme e Beijo). Ao salvar pela tela, a configuração passa a vir do banco (`origem = "BANCO"`); modelos/impressos que não estão na lista salva ficam inativos. `DELETE` volta ao arquivo (`origem = "ARQUIVO"`).
- Contrato dos endpoints de impressão e de `GET /configuracao-empresa` **inalterado** (`etiquetas.modeloPadrao`, `etiquetas.modelos[]` e `impressosConsignacao[]` passam a refletir a configuração em vigor, menos de 30 s em outras instâncias (cache de 20 s); na instância que gravou é imediato).
- Imagens: mesmas validações do upload da fatia D (PNG/JPEG por conteúdo, até 2 MB, sem SVG), banco > arquivo do projeto. Ver `docs/configuracao-empresa-imagens-integracao-frontend.md`.

## Etiquetas - `/configuracao-empresa/admin/etiquetas`
Catálogo: `ANEL`, `BRINCO`, `ROUPA1` (usa tamanho; logo, rodapé e instagram), `PIMACO`, `COSMETICO1` e `COSMETICO2` (logo).
| Método | Rota | Corpo | Resposta |
|---|---|---|---|
| GET | `/etiquetas` | - | `{ origem, modeloPadrao, modelos: [ { id, rotuloPadrao, rotulo, relatorio, usaTamanho, ativo, padrao, ordem, imagens: [ { parametro, origem: BANCO\|ARQUIVO\|NENHUMA, tipo, tamanho, largura, altura, atualizadoEm, atualizadoPor } ] } ] }` (ativos na ordem em vigor, depois os inativos) |
| PUT | `/etiquetas` | `{ "modelos": [ { "id", "ativo"?, "rotulo"? } ... ], "modeloPadrao": "ID" }` (a ordem da lista é a ordem de exibição; `ativo` padrão true; sem `rotulo` = rótulo padrão) | mesma resposta do GET |
| DELETE | `/etiquetas` | - | volta ao arquivo; mesma resposta |
| PUT | `/etiquetas/{id}/imagens/{parametro}` | multipart, campo `arquivo` (`parametro` = `logo`, `rodape` ou `instagram`, só os que o modelo aceita) | mesma resposta do GET |
| DELETE | `/etiquetas/{id}/imagens/{parametro}` | - | volta ao arquivo do projeto |
| GET | `/etiquetas/{id}/imagens/{parametro}/conteudo` | - | bytes da imagem em vigor (ver "Miniaturas"; com `ETag`) |
| GET | `/etiquetas/{id}/previa` | - | **PDF** com dados fictícios (`application/pdf`, `inline`); vale para qualquer modelo do catálogo, inclusive inativo (ver antes de ativar) |

Erros `400` (`menssage`): `Informe os modelos de etiqueta.` · `Modelo de etiqueta inexistente: X.` · `O modelo X foi informado mais de uma vez.` · `Deixe ao menos um modelo de etiqueta ativo.` · `O modelo padrão precisa estar ativo.` · `O modelo X é usado pelas requisições antigas de etiqueta e precisa ficar ativo.` (os modelos dos campos legados `BRINCO` e `ANEL` não podem ser desativados) · `Informe o rótulo.`/`O rótulo deve ter no máximo 80 caracteres.` · imagem inexistente para ativar. `404`: id ou parâmetro fora do catálogo.

## Impressos da consignação - `/configuracao-empresa/admin/impressos`
Tipos: `PADRAO` e `JOIAS`. Cada um escolhe rótulo, layout (com cliente / sem cliente) entre `layoutsDisponiveis` e cabeçalho/rodapé.
| Método | Rota | Corpo | Resposta |
|---|---|---|---|
| GET | `/impressos` | - | `{ origem, layoutsDisponiveis: [ "relConsig....jasper" ], impressos: [ { tipo, ativo, rotulo, relatorio, relatorioSemCliente, ordem, imagens: [ { parametro: cabecalho\|rodape, origem, ... } ] } ] }` |
| PUT | `/impressos` | `{ "impressos": [ { "tipo", "ativo"?, "rotulo", "relatorio", "relatorioSemCliente"? } ... ] }` (ordem da lista = ordem; sem `relatorioSemCliente` repete o `relatorio`) | mesma resposta do GET |
| DELETE | `/impressos` | - | volta ao arquivo |
| PUT/DELETE | `/impressos/{tipo}/imagens/{cabecalho\|rodape}` | multipart `arquivo` / - | mesma resposta do GET |
| GET | `/impressos/{tipo}/imagens/{cabecalho\|rodape}/conteudo` | - | **bytes da imagem em vigor** (miniatura): a enviada pela tela (banco) ou, sem ela, o arquivo da pasta de relatórios do servidor; `404` se não houver em nenhum dos dois |
| GET | `/impressos/{tipo}/previa?semCliente=false` | opcional `relatorio=` e `relatorioSemCliente=` para ver um layout do catálogo **antes de salvar** | **PDF** com dados fictícios |

Erros `400`: `Informe os impressos.` · `Tipo de impresso inexistente: X.` · `O impresso X foi informado mais de uma vez.` · `Layout de impresso inexistente neste sistema.` · `Deixe ao menos um impresso ativo.` · `Envie o cabeçalho|rodapé do impresso X antes de ativá-lo.` (só ativa com cabeçalho e rodapé enviados pela tela ou existentes na pasta de relatórios do servidor) · rótulo (obrigatório, até 80). `404`: tipo ou parte fora do catálogo.
A impressão real (`gerarRelatorio` da consignação) continua igual; sem cabeçalho/rodapé em lugar nenhum segue a mensagem `Imagem do impresso não encontrada na pasta de relatórios do servidor: ...` (400).

## Miniaturas (conteúdo das imagens)
URLs (relativas à API, todas `GET`, exigem login e `CONFIGURACAO_EMPRESA_GERENCIAR`):
- `/configuracao-empresa/admin/impressos/{tipo}/imagens/{cabecalho|rodape}/conteudo`
- `/configuracao-empresa/admin/etiquetas/{id}/imagens/{logo|rodape|instagram}/conteudo`

Resposta `200`: corpo = bytes da imagem, `Content-Type` real (`image/png` ou `image/jpeg`), `ETag` (assinatura do conteúdo, entre aspas) e `Cache-Control: no-cache, private` (o navegador guarda mas revalida; com `If-None-Match` volta `304` sem corpo). Prioridade: imagem enviada pela tela (banco) > arquivo do projeto/pasta de relatórios. `404` quando não há imagem em nenhum lugar, ou tipo/parte/parâmetro fora do catálogo; `401` sem login; `403` sem permissão.
**Como buscar no front:** como a rota exige o token, uma tag `<img src>` direta não envia o `Authorization`. Use `fetch(url, { headers: { Authorization: 'Bearer ' + token } })`, converta com `response.blob()` e use `URL.createObjectURL(blob)` no `src` (liberando com `URL.revokeObjectURL` ao trocar). Depois de enviar/restaurar uma imagem, busque de novo (o `ETag` muda). O campo `imagens[].origem` (`BANCO`/`ARQUIVO`/`NENHUMA`) indica se vale a pena buscar: `NENHUMA` = 404.

## Prévia
Sempre dados fictícios ("Produto de exemplo", "Cliente de Exemplo", documentos zerados): nenhum dado real do banco. Use `fetch` com o token e abra o blob em uma aba/iframe (a rota exige login).

## Histórico
`GET /configuracao-empresa/admin/historico` inclui: `chave` = `etiquetas`, `impressos`, `imagens.etiqueta.<ID>.<param>` e `imagens.impresso.<TIPO>.<parte>` (`grupo` = `MARCA`), ações `ALTERADO`/`RESTAURADO`; valores em texto descritivo (nunca bytes). Filtro `?chave=etiquetas` etc. Visível a quem tem `CONFIGURACAO_EMPRESA_GERENCIAR`.

## Banco
V105 (idempotente): `configuracao_etiqueta_modelo`, `configuracao_impresso` (nascem vazias) e ajuste da restrição de chaves de `configuracao_imagem` para aceitar as imagens de etiquetas e impressos.
