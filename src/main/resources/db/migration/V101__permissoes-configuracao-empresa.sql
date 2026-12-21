-- Etapa 2H, fatia B: permissões da configuração da empresa por tela. Idempotente (não duplica ao rodar de novo).
-- CONFIGURACAO_EMPRESA_GERENCIAR: marca, textos e cores; concedida ao perfil ADMIN (como as demais permissões de configuração).
-- CONFIGURACAO_SISTEMA_GERENCIAR (módulos e regras): NÃO é concedida a nenhum perfil aqui; ficará com o SUPER_ADMIN (fatia C).
INSERT INTO perfis_permissoes (perfil_id, permissao)
SELECT p.id, 'CONFIGURACAO_EMPRESA_GERENCIAR'
FROM perfis p
WHERE p.nome = 'ADMIN'
  AND NOT EXISTS (SELECT 1 FROM perfis_permissoes pp WHERE pp.perfil_id = p.id AND pp.permissao = 'CONFIGURACAO_EMPRESA_GERENCIAR');
