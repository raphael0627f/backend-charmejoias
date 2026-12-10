# Relatório de montagens de kit (PDF) — contrato para o front

Branch `fix/rota-acerto` · sem migration · sem prefixo `/api` · erros em `RestErrorMenssage` (`menssage`).

## Endpoint
`GET /montagens/relatorio?ids=1,2,3`

- `ids` (obrigatório): ids das montagens, separados por vírgula. A ordem enviada é a ordem do PDF; repetidos são ignorados. Máximo de 200.
- `dataAcerto`: **não é mais enviado**. Se vier (versão antiga do front), é ignorado, sem erro.
- Data do acerto de cada montagem: calculada no back, **por montagem**, com a mesma regra da sugestão do dialog da etiqueta: o marcador de tipo `TRABALHA` da agenda no dia da `dataEntrega` da montagem e o seu `dataAcerto`. Cada montagem pode ter uma data diferente no mesmo PDF. Sem marcador, marcador sem `dataAcerto` ou montagem sem data de entrega: imprime "Não definida" (não bloqueia). Consulta única à agenda para todas as montagens; não exige permissão de agenda.
- Permissão: a mesma do `GET /montagens/{id}` (qualquer usuário autenticado; não exige `MONTAGEM_GERENCIAR`, ao contrário da etiqueta).
- Resposta: `200`, `application/pdf`, `Content-Disposition: inline; filename=relatorio-montagens.pdf`.

## Conteúdo
A4 retrato, uma montagem abaixo da outra. Para cada uma:
- código e nome do cliente; cidade (município do endereço principal ou, sem principal, do primeiro; "-" se não houver); data do acerto; mostruário (descrição);
- as instruções na ordem da montagem, cada uma com a caixa desenhada: marcada (X) quando concluída, vazia quando não; o texto é impresso como está;
- sem instruções: "Nenhuma instrução cadastrada." (sem caixa).
- logo da empresa (a mesma dos relatórios de pedido) discreta, no canto superior direito de cada página (sem a imagem no servidor, o relatório sai sem logo);
- título "RELATÓRIO DE MONTAGEM DE KIT" no topo e "Página N" no rodapé de cada página.

Separador: uma linha pontilhada separa uma montagem da outra, **só entre montagens na mesma página**: não há linha antes da primeira, depois da última, no topo de uma página nova nem depois de uma montagem que termina a página (e o cabeçalho repetido de uma montagem que continua não leva linha).

Paginação: uma montagem não é cortada entre páginas (a que não couber vai inteira para a página seguinte). Só uma montagem maior que uma página continua na seguinte, repetindo o cabeçalho (cliente, cidade, data e mostruário).

## Erros (400/404, JSON `menssage`)
| situação | status | mensagem |
|---|---|---|
| `ids` ausente | 400 | erro padrão do Spring para parâmetro obrigatório |
| mais de 200 ids | 400 | "Informe no máximo 200 montagens por vez." |
| montagem inexistente | 404 | "Montagem não encontrada." (a API padroniza o texto do 404, sem o id) |
| montagem CANCELADA | 400 | "A montagem 3 está CANCELADA e não pode ter o relatório impresso." (vários: "As montagens 3, 4 estão CANCELADAS e não podem ter o relatório impresso.") |

Decisão: montagem cancelada é **recusada** (como na etiqueta), listando quais; nenhum PDF é gerado. O front pode ocultar/desmarcar canceladas na seleção. Concluída e as demais entram normalmente.
