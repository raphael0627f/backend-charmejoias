-- novo status REVISAO do pedido (alternador dentro de SEPARADO): amplia o CHECK de pedidos.status
ALTER TABLE pedidos DROP CONSTRAINT IF EXISTS chk_pedidos_status;
ALTER TABLE pedidos ADD CONSTRAINT chk_pedidos_status
    CHECK (status IN ('PRODUCAO', 'PENDENTE', 'SEPARACAO', 'SEPARADO', 'REVISAO', 'ENVIADO', 'CANCELADO'));
