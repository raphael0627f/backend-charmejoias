# Imagens da marca por tela - contrato para o frontend (etapa 2H, fatia D)

As imagens ficam **no banco** (entram no backup). Sem imagem enviada vale a do arquivo/classpath da instalação. As URLs públicas **não mudam**.

Imagens: `logo`, `icone`, `favicon`, `logo-relatorio` (a logo usada nos PDFs; não tem URL pública).

## Permissão
`CONFIGURACAO_EMPRESA_GERENCIAR` (ADMIN). Sem ela: `403` em todas as rotas abaixo. O super administrador **não** tem esta permissão. O GET público das imagens continua sem login.

## Endpoints (`/configuracao-empresa/admin/imagens`)
| Método | Rota | O que faz |
|---|---|---|
| GET | `/configuracao-empresa/admin/imagens` | Lista as 4 imagens: `nome`, `rotulo`, `origem` (`BANCO` = enviada pela tela, `PADRAO` = arquivo da instalação, `NENHUMA`), `tipo`, `tamanho`, `largura`, `altura`, `atualizadoEm`, `atualizadoPor`, `limiteBytes`, `url` (visualização) |
| PUT | `/configuracao-empresa/admin/imagens/{nome}` | Envia a imagem. `multipart/form-data`, campo **`arquivo`**. Responde `200` com o item atualizado |
| DELETE | `/configuracao-empresa/admin/imagens/{nome}` | Restaura o padrão (remove a do banco). `200` com o item; sem imagem no banco também é `200` |
| GET | `/configuracao-empresa/admin/imagens/{nome}/conteudo` | Bytes da imagem em vigor (útil para pré-visualizar a logo dos relatórios); `Cache-Control: no-cache` |

`nome` fora da lista: `404` (`Imagem não encontrada.`).

## Regras do arquivo (validadas pelo CONTEÚDO; nome, extensão e Content-Type enviados são ignorados)
- Formatos: PNG e JPEG; ICO somente para `icone` e `favicon`. **SVG e GIF não são aceitos.**
- Limites: `logo` e `logo-relatorio` até **2 MB** e 4000 x 4000 px; `icone` e `favicon` até **512 KB** e 1024 x 1024 px; mínimo 16 x 16 px.
- Recusados: arquivo vazio, corrompido/truncado, com dados após o fim da imagem, com marcas de script/marcação embutidas.
- O envio de uma imagem idêntica à atual não gera novo histórico.

## Erros (`menssage`)
- `400`: `O arquivo enviado está vazio.` · `O arquivo enviado não é uma imagem PNG ou JPEG válida.` (ou `PNG, JPEG ou ICO` para ícone/favicon) · `Esta imagem aceita apenas arquivos PNG ou JPEG.` (ICO como logo) · `O arquivo enviado está corrompido ou não é uma imagem válida.` · `O arquivo enviado contém dados após o fim da imagem e foi recusado.` · `O arquivo enviado contém conteúdo não permitido em uma imagem.` · `A imagem é muito pequena: o mínimo é 16 x 16 pixels.` · `A imagem é muito grande: o máximo é 4000 x 4000 pixels.`
- `413`: `A imagem excede o tamanho máximo de 2 MB.` / `... 512 KB.`; acima de 5 MB o próprio limite do multipart também responde `413`.
- Falta o campo `arquivo`/tipo de conteúdo errado: erro de requisição padrão.
- Não existe envio de imagem pelo `PUT /configuracao-empresa/admin` (chave `imagens.*` lá = `400`).

## Leitura pública (inalterada)
`GET /configuracao-empresa/logo`, `/icone`, `/favicon` (e `ConfiguracaoEmpresaDTO.marca.logo/icone/favicon` continuam com as mesmas URLs). Prioridade: **imagem do banco > arquivo/classpath**. Imagem do banco vem com `ETag` (assinatura do conteúdo) e `Cache-Control: public, max-age=600`; o navegador revalida com `If-None-Match` e recebe `304` enquanto não mudar. Após trocar/restaurar, a nova imagem vale na hora no servidor; navegadores com cache podem levar até 10 min, a menos que o front acrescente `?v=<atualizadoEm>` na URL.
Favicon: sem favicon enviado e sem favicon configurado no arquivo, vale o ícone (inclusive o enviado); a instalação que define favicon em arquivo continua usando-o.

## Histórico
`GET /configuracao-empresa/admin/historico` passa a incluir as imagens (`chave` = `imagens.logo|icone|favicon|logo-relatorio`, `grupo` = `MARCA`, ação `ALTERADO`/`RESTAURADO`). `valorAnterior`/`valorNovo` são descrições (`image/png, 16978 bytes, 120x60, sha256 54e729...`), nunca os bytes. Filtro: `?chave=imagens.logo`. Aparece só para quem tem `CONFIGURACAO_EMPRESA_GERENCIAR`.

## Banco
V103 (idempotente): tabela `configuracao_imagem` (nasce vazia; nada muda ao aplicar).
