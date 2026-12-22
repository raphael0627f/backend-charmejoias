# Configuração da empresa por tela - contrato para o frontend (etapa 2H, fatia B)

Endpoints para editar, sem reiniciar o sistema, a marca (cores e textos), os módulos e as regras da empresa. O valor gravado no banco **sobrescreve** o do arquivo (`app.*`); sem valor gravado vale o arquivo. O `GET /configuracao-empresa` público **não mudou de contrato** e já devolve o valor em vigor (vale na hora na instância que gravou; em outra instância do servidor, em menos de 30 segundos: o cache dura 20 s). Os textos da marca (nome, nome curto, título da aba, descrição) recusam `<` e `>` (400).

Rotas sem prefixo `/api`. Erros no padrão `RestErrorMenssage` (campo `menssage`, com dois "s").

## 1. Permissões

| Permissão | Dá acesso a | Quem tem |
|---|---|---|
| `CONFIGURACAO_EMPRESA_GERENCIAR` | grupo `MARCA` (cores, textos, nome da empresa) | perfil ADMIN (V101); pode ser dada a qualquer perfil na tela de perfis |
| `CONFIGURACAO_SISTEMA_GERENCIAR` | grupos `MODULO` e `REGRA` | **nenhum perfil comum**; será do SUPER_ADMIN (fatia C) |

- Para entrar em qualquer rota de `/configuracao-empresa/admin` é preciso ter ao menos uma das duas (senão **403**).
- Cada chave exige a permissão do seu grupo; chave fora do papel responde **403** (`Você não tem permissão para alterar esta configuração.`) e, em alteração com várias chaves, nada é gravado.
- As permissões vão no token: usuário já logado precisa **entrar de novo** (ou renovar o token) para receber `CONFIGURACAO_EMPRESA_GERENCIAR`.
- Menu "Configurações" da empresa: mostrar quando `/auth/me` trouxer `CONFIGURACAO_EMPRESA_GERENCIAR` (marca) ou `CONFIGURACAO_SISTEMA_GERENCIAR` (módulos e regras).

## 2. `GET /configuracao-empresa/admin`
Lista **só as chaves que o usuário pode editar**. Resposta `200` (array):

```json
[
  { "chave": "marca.cor-primaria", "grupo": "MARCA", "rotulo": "Cor primária", "tipo": "COR",
    "valor": "#d4af37", "valorArquivo": "#d4af37", "origem": "ARQUIVO", "dependeDe": [] },
  { "chave": "modulos.fluxo-caixa", "grupo": "MODULO", "rotulo": "Fluxo de caixa", "tipo": "BOOLEAN",
    "valor": "true", "valorArquivo": "true", "origem": "ARQUIVO", "dependeDe": ["modulos.financeiro"] }
]
```
- `grupo`: `MARCA` | `MODULO` | `REGRA`. `tipo`: `BOOLEAN` (`"true"`/`"false"`), `COR` (`#rrggbb`), `TEXTO`. Todos os valores trafegam como **texto**.
- `valor` = em vigor; `valorArquivo` = padrão da instalação; `origem` = `BANCO` (gravado pela tela) ou `ARQUIVO`. O botão "Voltar ao padrão" só faz sentido quando `origem = BANCO`.
- `dependeDe`: módulos de que este depende (use para desabilitar/explicar o interruptor).
- Chaves (29): módulos `modulos.pedidos|agenda|planejador-rota|fluxo-caixa|financeiro|infinitepay|nota-fiscal|spc|montagem|mostruario|indicadores|backup|joias`; regras `regras.ncm-padrao`, `regras.unidade-padrao`, `regras.referencia-obrigatoria-em-variavel`, `regras.datas-consignacao-obrigatorias`, `regras.mostrar-data-pre-acerto-na-consignacao`, `regras.mostrar-pre-acerto-no-acerto`, `regras.impresso-mostra-data-criacao`, `regras.etiqueta-imprime-referencia`, `regras.permitir-produtos-extras`; marca `marca.cor-primaria`, `marca.cor-primaria-escura`, `marca.cor-secundaria`, `marca.titulo-aba`, `marca.descricao`, `empresa.nome`, `empresa.nome-curto`. Imagens, links, etiquetas e impressos entram em fatias futuras.

## 3. `PUT /configuracao-empresa/admin`
```json
{ "alteracoes": [ { "chave": "marca.cor-primaria", "valor": "#112233" } ], "confirmar": false }
```
Grava todas as alterações **ou nenhuma** (uma transação, com registro no histórico). Valor igual ao já em vigor não gera registro. Não é possível repetir a mesma chave.

**200** - gravado: `{ "itens": [ ...itens com o valor em vigor... ] }` (mesmo formato da lista).

**409 - exige confirmação** (nada foi gravado) quando se desliga um módulo com dados. Reenviar o mesmo corpo com `"confirmar": true` depois que o usuário confirmar:
```json
{ "menssage": "A alteração afeta dados existentes e precisa de confirmação. Nenhuma configuração foi gravada.",
  "confirmacaoNecessaria": true,
  "avisos": [ { "chave": "modulos.financeiro", "modulo": "Financeiro", "mensagem": "Existem 3 título(s) a receber e 2 título(s) a pagar em aberto e 1 recorrência(s) ativa(s). ... Os dados não serão apagados e voltam a ficar disponíveis quando o módulo for ligado novamente." } ] }
```
Mostrar `avisos[].mensagem` em um diálogo de confirmação. **Nenhum dado é apagado nunca**; módulo desligado apenas responde 404 nas suas rotas e tem os agendamentos suspensos.

Avisos por módulo (só aparecem se houver o que contar; backup sempre avisa):
- `modulos.financeiro`: títulos a receber (`ABERTO`, `RECEBIDO_PARCIAL`) e a pagar (`ABERTO`, `PAGO_PARCIAL`) em aberto e recorrências ativas.
- `modulos.nota-fiscal`: notas enviadas ou com cancelamento solicitado e rascunhos.
- `modulos.infinitepay`: eventos pendentes/em revisão e links de pagamento ativos.
- `modulos.joias`: consignações e pedidos do tipo Joia e acertos de joia.
- `modulos.montagem`: montagens abertas ou em andamento. `modulos.pedidos`: pedidos em andamento.
- `modulos.backup`: texto fixo (o backup automático diário deixa de ser executado).

**400** (`menssage` formal) - exemplos:
- `Configuração desconhecida: x.` / `A configuração "Cor primária" foi informada mais de uma vez.`
- `A cor informada para "Cor primária" deve estar no formato #rrggbb.`
- `A cor primária escura deve ter contraste mínimo de 4,5:1 com o fundo branco (valor informado: 3,85:1).`
- `O NCM padrão deve ter exatamente 8 dígitos.` / `A unidade padrão deve ter de 1 a 6 letras.`
- `O valor de "Joias (cadastro e acerto de joias)" deve ser verdadeiro ou falso.`
- `O valor de "Título da aba do navegador" deve ser informado e respeitar o tamanho máximo permitido.`
- Dependência: `O módulo "Fluxo de caixa" depende do módulo "Financeiro". Ligue o módulo "Financeiro" ou desligue o módulo "Fluxo de caixa".` (vale para ligar o dependente com o requisito desligado e para desligar o requisito com o dependente ligado; desligar os dois na **mesma** requisição é válido).

### Validações (a API é a autoridade; o front pode repetir para dar retorno imediato)
- Formato: `#rrggbb` (6 dígitos hexadecimais) para cores; NCM = 8 dígitos; unidade = 1 a 6 letras; título da aba até 80 caracteres; descrição até 200; nome até 100; nome curto até 40; booleanos `"true"`/`"false"`.
- **Contraste**: só a `marca.cor-primaria-escura` é testada, contra o **fundo branco `#ffffff`**, com razão mínima **4,5:1** (WCAG AA; mesma fórmula de `src/lib/cor.ts`: canal linear com limiar 0,03928, luminância 0,2126/0,7152/0,0722 e razão `(L1+0,05)/(L2+0,05)`). Motivo: é a cor usada em texto e links sobre fundo claro (e-mails e telas). A `cor-primaria` (fundos e botões, o front ajusta o texto sobre ela) e a `cor-secundaria` só exigem o formato.
- Dependências entre módulos (verificadas pelo código): `fluxo-caixa` e `infinitepay` dependem de `financeiro`; `montagem` e `planejador-rota` dependem de `pedidos`. Os demais (indicadores, backup, spc, agenda, nota-fiscal, joias, mostruário) não dependem de outro módulo.

## 4. `DELETE /configuracao-empresa/admin/{chave}?confirmar=false`
Apaga o valor gravado: a chave volta a valer o do arquivo. Mesma regra de permissão por grupo. Se voltar ao padrão **desligar** um módulo com dados, responde **409** com `avisos` (como no PUT); repetir com `?confirmar=true`. Resposta `200`: `{ "itens": [ item com o valor em vigor ] }`. Chave desconhecida: **400**.

## 5. `GET /configuracao-empresa/admin/historico?chave=&page=0&size=20`
Página (`Page` padrão do Spring: `content`, `totalElements`, ...) em ordem do mais recente. `chave` é opcional. Só traz alterações das chaves que o usuário pode editar.
```json
{ "content": [ { "id": 7, "chave": "marca.cor-primaria", "rotulo": "Cor primária", "grupo": "MARCA", "acao": "ALTERADO",
                 "valorAnterior": "#d4af37", "valorNovo": "#112233", "alteradoEm": "2026-12-21T14:30:00", "alteradoPor": "Maria" } ],
  "totalElements": 1 }
```
- `acao`: `ALTERADO` ou `RESTAURADO` (voltou ao arquivo; `valorNovo` nulo).
- `alteradoPor`: primeiro nome (ou login) de quem alterou. Quando o autor é o super admin e quem consulta **não** tem `CONFIGURACAO_SISTEMA_GERENCIAR`, ou quando o autor não existe mais, o campo vem `"Sistema"`. O front exibe o texto como veio.

## 6. Observações para as telas
- Após salvar, recarregar `GET /configuracao-empresa` para refletir cores, módulos e regras.
- Pré-visualização da marca e indicador de contraste podem usar `src/lib/cor.ts`; a mensagem de recusa vem da API.
- Telas previstas: Módulos (interruptores com diálogo de confirmação), Regras (formulário agrupado), Marca (cores/textos com pré-visualização), Histórico (tabela paginada).
- Banco: V100 (tabelas, fatia A) e V101 (permissão `CONFIGURACAO_EMPRESA_GERENCIAR` ao perfil ADMIN, idempotente). `CONFIGURACAO_SISTEMA_GERENCIAR` não é concedida a ninguém até a fatia C.
