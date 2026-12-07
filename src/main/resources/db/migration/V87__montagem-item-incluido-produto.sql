-- produto/variacao do item de pedido NO MOMENTO da inclusao na consignacao. Permite a conferencia da montagem
-- detectar troca de vinculo do item na separacao e produto retirado da consignacao. Registros existentes
-- ficam sem preenchimento (legado: conferencia inalterada).
ALTER TABLE montagens_mostruario_itens_incluidos ADD COLUMN IF NOT EXISTS produto_id UUID;
ALTER TABLE montagens_mostruario_itens_incluidos ADD COLUMN IF NOT EXISTS produto_variacao_id BIGINT;
