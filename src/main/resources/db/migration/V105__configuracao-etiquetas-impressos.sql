-- Etapa 2H, fatia F: modelos de etiqueta e impressos da consignação escolhidos pela tela. Idempotente.
-- Tabelas vazias = vale app.etiquetas / app.impressos do arquivo (comportamento de hoje). Com linhas, a tabela manda (modelos que não
-- estão nela ficam inativos). Os relatórios (.jasper) são sempre os do build: a tela só escolhe entre os que existem (catálogo no código).
CREATE TABLE IF NOT EXISTS configuracao_etiqueta_modelo (
    id VARCHAR(30) PRIMARY KEY,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    rotulo VARCHAR(80),
    ordem INTEGER NOT NULL DEFAULT 0,
    padrao BOOLEAN NOT NULL DEFAULT FALSE,
    atualizado_em TIMESTAMP NOT NULL DEFAULT now(),
    atualizado_por_id UUID REFERENCES usuarios (id) ON DELETE SET NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_configuracao_etiqueta_modelo_padrao ON configuracao_etiqueta_modelo (padrao) WHERE padrao;

CREATE TABLE IF NOT EXISTS configuracao_impresso (
    tipo VARCHAR(20) PRIMARY KEY CHECK (tipo IN ('PADRAO', 'JOIAS')),
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    rotulo VARCHAR(80) NOT NULL,
    relatorio VARCHAR(100) NOT NULL,
    relatorio_sem_cliente VARCHAR(100) NOT NULL,
    ordem INTEGER NOT NULL DEFAULT 0,
    atualizado_em TIMESTAMP NOT NULL DEFAULT now(),
    atualizado_por_id UUID REFERENCES usuarios (id) ON DELETE SET NULL
);

-- imagens de cabeçalho/rodapé dos impressos e logo/rodapé/instagram das etiquetas usam a tabela de imagens da fatia D
-- (chaves imagens.impresso.<TIPO>.<cabecalho|rodape> e imagens.etiqueta.<ID>.<logo|rodape|instagram>)
ALTER TABLE configuracao_imagem DROP CONSTRAINT IF EXISTS configuracao_imagem_chave_check;
ALTER TABLE configuracao_imagem ALTER COLUMN chave TYPE VARCHAR(100);
ALTER TABLE configuracao_imagem DROP CONSTRAINT IF EXISTS ck_configuracao_imagem_chave;
ALTER TABLE configuracao_imagem ADD CONSTRAINT ck_configuracao_imagem_chave CHECK (
    chave IN ('imagens.logo', 'imagens.icone', 'imagens.favicon', 'imagens.logo-relatorio')
    OR chave ~ '^imagens\.impresso\.(PADRAO|JOIAS)\.(cabecalho|rodape)$'
    OR chave ~ '^imagens\.etiqueta\.[A-Z0-9_]+\.(logo|rodape|instagram)$');
