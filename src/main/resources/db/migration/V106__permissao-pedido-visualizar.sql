-- Leituras passam a exigir permissão. Pedidos não tinha permissão própria: cria PEDIDO_VISUALIZAR e concede a todos os perfis que já existem
-- (ninguém deixa de ver o que via), menos o super administrador, que não opera o sistema. Perfis criados depois marcam na tela de perfis.
INSERT INTO perfil_permissoes (perfil_id, permissao)
SELECT p.id, 'PEDIDO_VISUALIZAR' FROM perfis p
 WHERE p.nome <> 'SUPER_ADMIN'
   AND NOT EXISTS (SELECT 1 FROM perfil_permissoes x WHERE x.perfil_id = p.id AND x.permissao = 'PEDIDO_VISUALIZAR');
