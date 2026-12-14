# Telefone do endereço (somente clientes) e planilha do Planejador de Rotas — contrato para o front

Branch `feat/fluxo-forma-pagamento` · migration **V92** (aditiva) · sem prefixo `/api` · erros em `RestErrorMenssage` (`menssage`).

## Campo
`telefone` (string, opcional, até 20 caracteres) no endereço. Texto livre como o telefone do cliente (o back não aplica máscara: grava o que o front enviar, sem espaços nas pontas; vazio vira `null`). Acima de 20 caracteres: 400 "O telefone do endereço deve ter no máximo 20 caracteres."

## Onde trafega
- `POST /clientes` e `PUT /clientes/{id}`: `enderecos[].telefone` (aceito e gravado).
- Respostas de cliente (`GET /clientes`, `/clientes/{id}`): `enderecos[].telefone` (`null` quando não há).
- Planejador de Rotas: `PlanejadorRotaClienteResponseDTO.endereco.telefone` (junto de `latitude` e `longitude`, que já existiam) — dados para o dialog do cliente da rota.
- **Somente clientes:** em empresa e usuário o campo é **ignorado** (nunca gravado; volta `null`); os formulários desses cadastros não devem exibi-lo. Cópias/leituras de endereço em montagem/etiqueta, notas fiscais, SPC, e-mails e InfinitePay **não usam** o telefone do endereço (inalterados).

## Planilha do Planejador de Rotas (`PlanejadorRotaXlsxService`)
A coluna de telefone (índice 13, a mesma de hoje) passa a trazer o **telefone do endereço selecionado** do cliente na linha da rota; se o endereço não tiver telefone, usa o que já era usado (o celular do cliente). Nenhuma outra coluna mudou.
