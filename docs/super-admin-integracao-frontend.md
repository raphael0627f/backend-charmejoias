# Super administrador e troca obrigatória da senha inicial - contrato para o frontend (etapa 2H, fatia C)

## 1. Login e `/auth/me`: dois campos novos
`POST /auth/login`, `POST /auth/refresh`, `POST /auth/trocar-senha` e `GET /auth/me` passam a trazer, além dos campos atuais:

| Campo | Significado |
|---|---|
| `trocarSenha` (boolean) | `true` = a senha ainda é a inicial/provisória: abrir **somente** a tela de troca de senha |
| `superAdmin` (boolean) | `true` = conta de super administrador: abrir **somente** o painel de configuração do sistema (sem menu nem rotas do ERP) |

Exemplo (super administrador): `{ "usuario": "...", "nome": "Suporte", "perfil": "SUPER_ADMIN", "permissoes": ["CONFIGURACAO_SISTEMA_GERENCIAR"], "trocarSenha": false, "superAdmin": true }`.

## 2. Super administrador
- Perfil `SUPER_ADMIN` (fixo) com **uma única permissão**: `CONFIGURACAO_SISTEMA_GERENCIAR` (módulos, regras e histórico). Não recebe nenhuma permissão do ERP.
- Criado na subida do servidor, **somente** se as variáveis de ambiente `APP_SUPERADMIN_USUARIO` e `APP_SUPERADMIN_SENHA` estiverem definidas e ainda não existir um super administrador (senha com no mínimo 12 caracteres, letras e números; guardada com hash; nunca registrada em log). Sem as variáveis nada acontece. Nenhuma senha fica em código ou migration.
- **Rotas permitidas** a ele: `/auth/me`, `/auth/refresh`, `/auth/logout`, `/auth/trocar-senha` e `/configuracao-empresa/**` (painel). **Qualquer outra rota do ERP, inclusive as de leitura, responde `403`** com `menssage`: `Esta conta tem acesso apenas ao painel de configuração do sistema.`
- O painel usa os endpoints de `docs/configuracao-empresa-admin-integracao-frontend.md` (ele só enxerga e altera os grupos `MODULO` e `REGRA`).
- **Invisível** para os demais usuários (a API trata como inexistente):
  - `GET/PUT/DELETE /usuarios...` sobre ele: `404`; some da lista `GET /usuarios` e da busca.
  - Perfil `SUPER_ADMIN`: some de `GET /perfis`; `GET/PUT/DELETE /perfis/{id}` dele: `404`.
  - Atribuir esse perfil a um usuário: `404` (`Perfil não encontrado`). O nome `SUPER_ADMIN` é reservado.
  - A permissão `CONFIGURACAO_SISTEMA_GERENCIAR` **não pode ser concedida pela tela de perfis** (`403`: `Você não tem permissão para conceder esta permissão.`). O front deve ocultar essa permissão na lista de permissões editáveis.
  - Autoria: em qualquer `createdBy`/`updatedBy` (objeto `UsuarioResumoDTO`) o super administrador aparece como `{ "id": null, "usuario": "Sistema", "primeiroNome": "Sistema", "sobrenome": null }`. No histórico da configuração, `alteradoPor` = `"Sistema"` para quem não tem `CONFIGURACAO_SISTEMA_GERENCIAR`.
- O último super administrador ativo não pode ser inativado nem trocar de perfil (`400`).

## 3. Troca obrigatória da senha inicial do ADMIN
- Coluna nova `usuarios.senha_provisoria`. A migration V102 marca o usuário `admin` **somente se a senha gravada ainda é exatamente o hash da senha inicial do seed (V36)**, sem expor a senha. Quem já trocou a senha (hash diferente) **não** é afetado; rodar a migration de novo não remarca ninguém.
- Enquanto `trocarSenha = true` (no login, no `/auth/me` e no token), **todas** as rotas, exceto `/auth/me`, `/auth/refresh`, `/auth/logout` e `/auth/trocar-senha`, respondem `403` com `menssage`: `Para continuar, é necessário trocar a senha inicial.` O front deve abrir direto a tela de troca ao ver `trocarSenha = true`.

### `POST /auth/trocar-senha` (qualquer usuário autenticado; também serve para troca voluntária)
Corpo: `{ "senhaAtual": "...", "novaSenha": "..." }`. Resposta `200`: **o mesmo corpo do login** (novos `token` e `refreshToken`, `trocarSenha: false`); o front deve **substituir os tokens** guardados. A marca é limpa, os refresh tokens anteriores são revogados e o token antigo continua restrito.
Erros `400` (`menssage`): `A senha atual informada não confere.` · `A nova senha deve ter no mínimo 8 caracteres.` · `A nova senha deve conter letras e números.` · `A nova senha não pode ser igual ao nome de usuário.` · `A nova senha deve ser diferente da senha atual.`
Validação de campos vazios: erro padrão com `errors[]`.

## 4. Banco
V102 (idempotente): `usuarios.senha_provisoria`, marca do ADMIN pelo critério acima, perfil `SUPER_ADMIN` com a permissão `CONFIGURACAO_SISTEMA_GERENCIAR`. **Atenção em ambientes de teste**: o `admin` de um banco com a senha inicial do seed passa a exigir a troca no primeiro login (use `/auth/trocar-senha` antes de qualquer outra chamada).
