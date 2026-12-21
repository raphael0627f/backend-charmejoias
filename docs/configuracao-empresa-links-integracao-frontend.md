# Links úteis por tela - contrato para o frontend (etapa 2H, fatia E)

Os links da página `/links` passam a ser cadastrados pelo usuário (tabela no banco). O `app.links` do arquivo vira só semente.

## Permissões (novas)
| Permissão | Para quê |
|---|---|
| `LINKS_VISUALIZAR` | ver a página de links (`GET /configuracao-empresa/links`) |
| `LINKS_GERENCIAR` | criar, editar, ativar/inativar, excluir e ordenar (também permite ver) |

A V104 concede `LINKS_GERENCIAR` ao perfil ADMIN e `LINKS_VISUALIZAR` a **todos os perfis existentes** (hoje todo usuário logado vê os links; ninguém deixa de ver). Perfis criados depois precisam marcar a permissão na tela de perfis. **Quem já está logado só passa a ter as permissões novas após novo login** (o JWT carrega as permissões).
Mostrar a página/menu "Links" quando o usuário tem `LINKS_VISUALIZAR` ou `LINKS_GERENCIAR`; mostrar o cadastro só com `LINKS_GERENCIAR`.

## Leitura (contrato inalterado)
`GET /configuracao-empresa/links` → `[ { "rotulo": "...", "url": "https://..." } ]`, só links **ativos**, na ordem cadastrada. Sem login `401`; sem `LINKS_VISUALIZAR`/`LINKS_GERENCIAR` `403`.

## Importação única
Na primeira leitura (ou primeira abertura do cadastro) com a tabela vazia e sem a marca de "já importado", os links de `app.links` são importados, **somente os https**; a marca é gravada na mesma transação (não duplica, nem em acessos simultâneos). Depois disso a tabela é a fonte: apagar todos os links não faz reaparecerem os do arquivo.
**Charme:** o link "Painel ecommerce" (`http://painel.charmejoias.com.br`) é http e **não é importado**; o usuário pode cadastrá-lo de novo se o painel responder em https. Os outros 7 são importados (Beijo: conferir `app.links` do perfil beijo na mesma regra).

## Cadastro (`LINKS_GERENCIAR`) - `/configuracao-empresa/admin/links`
| Método | Rota | Corpo | Resposta |
|---|---|---|---|
| GET | `/` | - | `[Item]` todos (inclusive inativos), por ordem |
| POST | `/` | `{ "rotulo", "url", "ativo"? }` (ativo padrão true) | `201 Item` (vai para o fim da lista) |
| PUT | `/{id}` | `{ "rotulo", "url", "ativo"? }` (sem `ativo` mantém) | `200 Item` |
| DELETE | `/{id}` | - | `204` |
| PUT | `/ordem` | `{ "ids": [ ...todos os ids na nova ordem... ] }` | `200 [Item]` |

`Item`: `id`, `rotulo`, `url`, `ordem`, `ativo`, `atualizadoEm`, `atualizadoPor`.

## Validações e erros (`menssage`)
- Rótulo obrigatório, até 80 caracteres, sem caracteres de controle: `Informe o rótulo do link.` / `O rótulo deve ter no máximo 80 caracteres.`
- URL obrigatória, até 500 caracteres, **somente `https://`** com domínio, sem espaços e sem `usuário:senha@`; `http:`, `javascript:`, `data:` e demais esquemas recusados: `Informe o endereço do link.` / `O endereço do link deve ser uma URL completa começando com https://.`
- Máximo de 50 links: `O limite é de 50 links.`
- Ordem que não traga todos os ids exatamente uma vez: `A nova ordem deve conter todos os links, sem repetição.` Todos `400`.
- Id inexistente: `404` `Link não encontrado.` Sem `LINKS_GERENCIAR`: `403`.
- O front deve renderizar os links com `rel="noopener noreferrer"` e `target="_blank"`.

## Histórico
`GET /configuracao-empresa/admin/historico` (e `?chave=links`) passa a incluir as alterações de links para quem tem `LINKS_GERENCIAR`: `chave = "links"`, `grupo = "LINKS"`, ação `ALTERADO` (criar/editar/reordenar) ou `RESTAURADO` (excluir); `valorAnterior`/`valorNovo` = `rótulo | url` (com `(inativo)` quando for o caso). Esse endpoint exige hoje `CONFIGURACAO_EMPRESA_GERENCIAR` ou `CONFIGURACAO_SISTEMA_GERENCIAR`; um perfil só com `LINKS_GERENCIAR` não alcança o histórico (a rota continua a da configuração).

## Banco
V104 (idempotente): tabelas `configuracao_link` (CHECK https) e `configuracao_link_controle` (marca da importação), permissões nos perfis.
