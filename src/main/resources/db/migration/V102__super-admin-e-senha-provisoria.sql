-- Etapa 2H, fatia C: perfil SUPER_ADMIN (painel de configuração do sistema) e troca obrigatória da senha inicial do ADMIN. Idempotente.
-- SENHA PROVISÓRIA: coluna nova em usuarios. O usuário só é marcado quando a senha gravada AINDA é exatamente o hash do seed da V36
-- (a senha inicial documentada); quem já trocou a senha (Charme, Beijo) tem outro hash e não é afetado.
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS senha_provisoria BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE usuarios u
   SET senha_provisoria = TRUE
  FROM perfis p
 WHERE p.id = u.perfil_id AND p.nome = 'ADMIN' AND u.usuario = 'admin'
   AND u.senha = '$2b$12$dWb4NSFETNyOIeWHHFJ4UegXfgROa1ngepa2wyrPc.bmWTR.HEe5u'
   AND u.senha_provisoria = FALSE;

-- perfil SUPER_ADMIN: SOMENTE a permissão do painel (módulos, regras e histórico). Não recebe nenhuma permissão do ERP.
-- O usuário é criado na subida da aplicação por variáveis de ambiente (APP_SUPERADMIN_USUARIO e APP_SUPERADMIN_SENHA); nenhuma senha fica na migration.
INSERT INTO perfis (nome, created_at, updated_at)
SELECT 'SUPER_ADMIN', now(), now()
WHERE NOT EXISTS (SELECT 1 FROM perfis WHERE nome = 'SUPER_ADMIN');

INSERT INTO perfis_permissoes (perfil_id, permissao)
SELECT p.id, 'CONFIGURACAO_SISTEMA_GERENCIAR'
  FROM perfis p
 WHERE p.nome = 'SUPER_ADMIN'
   AND NOT EXISTS (SELECT 1 FROM perfis_permissoes pp WHERE pp.perfil_id = p.id AND pp.permissao = 'CONFIGURACAO_SISTEMA_GERENCIAR');
