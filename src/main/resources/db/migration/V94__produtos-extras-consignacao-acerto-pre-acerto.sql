-- Etapa 2D: produtos extras. Itens que entram na consignação, no pré-acerto e no acerto fora da lista normal, marcados "extra".
-- Idempotente: o banco da Beijo já tem essas colunas (V40/V41 da Beijo); linhas existentes ficam extra = false.
ALTER TABLE consignacoes_produtos
    ADD COLUMN IF NOT EXISTS extra BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE pre_acertos_consignacao_produtos
    ADD COLUMN IF NOT EXISTS extra BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE acertos_consignacao_produtos
    ADD COLUMN IF NOT EXISTS extra BOOLEAN NOT NULL DEFAULT FALSE;
