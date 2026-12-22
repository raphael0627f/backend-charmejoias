-- Etapa 2H, fatia E: links úteis da página /links cadastrados pela tela (antes só em app.links do arquivo). Idempotente.
-- configuracao_link_controle guarda a marca de "links do arquivo já importados" (uma linha só), para a importação acontecer uma única vez.
CREATE TABLE IF NOT EXISTS configuracao_link (
    id BIGSERIAL PRIMARY KEY,
    rotulo VARCHAR(80) NOT NULL,
    url VARCHAR(500) NOT NULL CHECK (url ~* '^https://'),
    ordem INTEGER NOT NULL DEFAULT 0,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    criado_em TIMESTAMP NOT NULL DEFAULT now(),
    atualizado_em TIMESTAMP NOT NULL DEFAULT now(),
    atualizado_por_id UUID REFERENCES usuarios (id) ON DELETE SET NULL
);
CREATE INDEX IF NOT EXISTS idx_configuracao_link_ordem ON configuracao_link (ordem, id);

CREATE TABLE IF NOT EXISTS configuracao_link_controle (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    importado_em TIMESTAMP NOT NULL DEFAULT now()
);

-- LINKS_GERENCIAR (criar, editar, excluir, ordenar) ao ADMIN.
INSERT INTO perfis_permissoes (perfil_id, permissao)
SELECT p.id, 'LINKS_GERENCIAR'
FROM perfis p
WHERE p.nome = 'ADMIN'
  AND NOT EXISTS (SELECT 1 FROM perfis_permissoes pp WHERE pp.perfil_id = p.id AND pp.permissao = 'LINKS_GERENCIAR');

-- LINKS_VISUALIZAR a todos os perfis existentes (hoje qualquer usuário logado vê os links; ninguém deixa de ver), menos o SUPER_ADMIN.
INSERT INTO perfis_permissoes (perfil_id, permissao)
SELECT p.id, 'LINKS_VISUALIZAR'
FROM perfis p
WHERE p.nome <> 'SUPER_ADMIN'
  AND NOT EXISTS (SELECT 1 FROM perfis_permissoes pp WHERE pp.perfil_id = p.id AND pp.permissao = 'LINKS_VISUALIZAR');
