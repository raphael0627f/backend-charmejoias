-- Excedente do PRE-ACERTO (recebimento manual acima do saldo do titulo de pre-acerto). Generaliza excedente_acerto (acerto passa a ser opcional e ganha
-- origem + vinculos ao recebimento); mesmo destino do acerto (credito do cliente ou devolucao). Nao altera nenhum dado existente: todos os excedentes atuais
-- continuam origem 'ACERTO'. Idempotente.

ALTER TABLE excedente_acerto ALTER COLUMN acerto_id DROP NOT NULL;
ALTER TABLE excedente_acerto ADD COLUMN IF NOT EXISTS origem VARCHAR(20) NOT NULL DEFAULT 'ACERTO';
ALTER TABLE excedente_acerto ADD COLUMN IF NOT EXISTS recebimento_id BIGINT REFERENCES conta_receber_recebimento (id);
ALTER TABLE excedente_acerto ADD COLUMN IF NOT EXISTS pre_acerto_id BIGINT;
ALTER TABLE excedente_acerto ADD COLUMN IF NOT EXISTS conta_receber_id BIGINT REFERENCES conta_receber (id);
ALTER TABLE excedente_acerto DROP CONSTRAINT IF EXISTS ck_excedente_origem;
ALTER TABLE excedente_acerto ADD CONSTRAINT ck_excedente_origem CHECK (
    (origem = 'ACERTO' AND acerto_id IS NOT NULL)
    OR (origem = 'PRE_ACERTO' AND acerto_id IS NULL AND recebimento_id IS NOT NULL));
-- um excedente por recebimento
CREATE UNIQUE INDEX IF NOT EXISTS uk_excedente_recebimento ON excedente_acerto (recebimento_id) WHERE recebimento_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_excedente_pre_acerto ON excedente_acerto (pre_acerto_id) WHERE pre_acerto_id IS NOT NULL;

-- parte do valor pago do recebimento que superou o saldo do titulo (valor_total = principal + excedente + juros + multa - desconto)
ALTER TABLE conta_receber_recebimento ADD COLUMN IF NOT EXISTS valor_excedente NUMERIC(15, 2) NOT NULL DEFAULT 0;

-- lote de credito: nova origem
ALTER TABLE credito_cliente_lote DROP CONSTRAINT IF EXISTS credito_cliente_lote_origem_tipo_check;
ALTER TABLE credito_cliente_lote DROP CONSTRAINT IF EXISTS ck_credito_lote_origem;
ALTER TABLE credito_cliente_lote ADD CONSTRAINT credito_cliente_lote_origem_tipo_check CHECK (origem_tipo IN ('EXCEDENTE_ACERTO', 'EXCEDENTE_PRE_ACERTO', 'LANCAMENTO_MANUAL'));
ALTER TABLE credito_cliente_lote ADD CONSTRAINT ck_credito_lote_origem CHECK (
    (origem_tipo IN ('EXCEDENTE_ACERTO', 'EXCEDENTE_PRE_ACERTO') AND origem_id IS NOT NULL) OR (origem_tipo = 'LANCAMENTO_MANUAL' AND motivo IS NOT NULL));
CREATE UNIQUE INDEX IF NOT EXISTS uk_credito_lote_excedente_pre_acerto_ativo ON credito_cliente_lote (origem_id) WHERE origem_tipo = 'EXCEDENTE_PRE_ACERTO' AND situacao = 'ATIVO';
