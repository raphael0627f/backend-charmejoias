-- Etapa 2H, fatia D: imagens da marca enviadas pela tela (logo, ícone, favicon e logo dos relatórios), guardadas no banco da empresa
-- (entram no backup). Sem linha para a chave vale a imagem do arquivo/classpath, então a tabela nasce vazia e nada muda. Idempotente.
-- O histórico (quem, quando, anterior, novo) usa a configuracao_empresa_auditoria da V100, com as chaves imagens.*.
CREATE TABLE IF NOT EXISTS configuracao_imagem (
    chave VARCHAR(40) PRIMARY KEY CHECK (chave IN ('imagens.logo', 'imagens.icone', 'imagens.favicon', 'imagens.logo-relatorio')),
    conteudo BYTEA NOT NULL,
    tipo_mime VARCHAR(50) NOT NULL,
    tamanho INTEGER NOT NULL,
    sha256 CHAR(64) NOT NULL,
    largura INTEGER NOT NULL,
    altura INTEGER NOT NULL,
    atualizado_em TIMESTAMP NOT NULL DEFAULT now(),
    atualizado_por_id UUID REFERENCES usuarios (id) ON DELETE SET NULL
);
