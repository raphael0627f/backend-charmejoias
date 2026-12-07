-- marca no item do pedido de que ele aceita trocar o vinculo com produto na separacao (item avulso ou
-- vindo de avulso). Antes a regra era deduzida da categoria/descricao e o item sumia da regra ao ser trocado
-- por produto de outra categoria. Itens da categoria vinculavel seguem cobertos pela regra da categoria.
ALTER TABLE pedidos_produtos ADD COLUMN IF NOT EXISTS aceita_troca_vinculo BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE pedidos_produtos
   SET aceita_troca_vinculo = TRUE
 WHERE aceita_troca_vinculo = FALSE
   AND ((produto_id IS NULL AND joia_id IS NULL)
        OR (produto_id IS NOT NULL AND descricao IS NOT NULL AND btrim(descricao) <> ''));
