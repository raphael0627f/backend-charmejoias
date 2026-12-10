-- marca o "valor a pagar" digitado pelo usuario no cliente da rota (rotas existentes ficam como automaticas)
ALTER TABLE planejador_rota_clientes ADD COLUMN valor_a_pagar_manual BOOLEAN NOT NULL DEFAULT FALSE;
