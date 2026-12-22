-- Etapa 2H, fatia A: configuração da empresa editável por tela. Valores gravados aqui SOBRESCREVEM os de arquivo (app.*);
-- sem linha para a chave vale o arquivo, então a tabela nasce vazia e nenhuma instalação muda de comportamento.
-- Idempotente: pode rodar de novo sem efeito. Perfis e permissões ficam para as fatias B e C.
CREATE TABLE IF NOT EXISTS configuracao_empresa (
    chave VARCHAR(100) PRIMARY KEY,
    valor TEXT NOT NULL,
    tipo VARCHAR(20) NOT NULL,
    atualizado_em TIMESTAMP NOT NULL DEFAULT now(),
    atualizado_por_id UUID REFERENCES usuarios (id) ON DELETE SET NULL
);

-- histórico de alterações: quem, quando, chave, valor anterior e novo (valor_novo nulo = voltou ao padrão do arquivo)
CREATE TABLE IF NOT EXISTS configuracao_empresa_auditoria (
    id BIGSERIAL PRIMARY KEY,
    chave VARCHAR(100) NOT NULL,
    acao VARCHAR(20) NOT NULL CHECK (acao IN ('ALTERADO', 'RESTAURADO')),
    valor_anterior TEXT,
    valor_novo TEXT,
    alterado_em TIMESTAMP NOT NULL DEFAULT now(),
    alterado_por_id UUID REFERENCES usuarios (id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_configuracao_empresa_auditoria_chave
    ON configuracao_empresa_auditoria (chave, alterado_em DESC);
