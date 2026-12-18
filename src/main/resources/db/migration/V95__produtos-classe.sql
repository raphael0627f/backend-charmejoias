-- Etapa 2E, fatia B: classe do produto (PRODUTO | JOIA) em produtos e produtos_variacoes.
-- Idempotente: pode rodar em banco que já tenha a coluna e as restrições (estado Beijo).
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = current_schema() AND table_name = 'produtos' AND column_name = 'classe') THEN
        ALTER TABLE produtos ADD COLUMN classe VARCHAR(20);
    END IF;
    UPDATE produtos SET classe = 'PRODUTO' WHERE classe IS NULL;
    ALTER TABLE produtos ALTER COLUMN classe SET DEFAULT 'PRODUTO';
    ALTER TABLE produtos ALTER COLUMN classe SET NOT NULL;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = current_schema() AND table_name = 'produtos_variacoes' AND column_name = 'classe') THEN
        ALTER TABLE produtos_variacoes ADD COLUMN classe VARCHAR(20);
    END IF;
    -- a variação herda a classe do produto pai
    UPDATE produtos_variacoes v SET classe = p.classe
      FROM produtos p
     WHERE v.produto_id = p.id AND v.classe IS NULL;
    UPDATE produtos_variacoes SET classe = 'PRODUTO' WHERE classe IS NULL;
    ALTER TABLE produtos_variacoes ALTER COLUMN classe SET DEFAULT 'PRODUTO';
    ALTER TABLE produtos_variacoes ALTER COLUMN classe SET NOT NULL;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_produtos_classe'
                   AND conrelid = 'produtos'::regclass) THEN
        ALTER TABLE produtos ADD CONSTRAINT ck_produtos_classe CHECK (classe IN ('PRODUTO', 'JOIA'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_produtos_variacoes_classe'
                   AND conrelid = 'produtos_variacoes'::regclass) THEN
        ALTER TABLE produtos_variacoes ADD CONSTRAINT ck_produtos_variacoes_classe CHECK (classe IN ('PRODUTO', 'JOIA'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_produtos_classe ON produtos (classe);
CREATE INDEX IF NOT EXISTS idx_produtos_variacoes_classe ON produtos_variacoes (classe);
