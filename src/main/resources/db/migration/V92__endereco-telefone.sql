-- 6.11: "Telefone do endereço" (opcional). Usado somente em endereços de CLIENTES (hoje, na planilha do Planejador de Rotas);
-- empresa, usuário e demais cadastros que reutilizam a tabela não gravam o campo. Aditiva: endereços existentes ficam com o telefone nulo.
ALTER TABLE enderecos ADD COLUMN telefone VARCHAR(20);
