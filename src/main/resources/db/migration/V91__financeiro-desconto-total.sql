-- Financeiro 6.11: baixa com desconto total (valor total zero) em Contas a Receber e Contas a Pagar.
-- Nova origem DESCONTO: quita o saldo inteiro do título só com desconto, SEM banco, SEM forma de pagamento e SEM movimentação bancária (fora do caixa).
-- Aditiva: nenhum dado existente é alterado (recebimentos e pagamentos atuais continuam origem BANCO/INFINITEPAY/CREDITO_CLIENTE com valor total > 0).

-- recebimentos
ALTER TABLE conta_receber_recebimento DROP CONSTRAINT conta_receber_recebimento_valor_total_check;
ALTER TABLE conta_receber_recebimento DROP CONSTRAINT ck_recebimento_origem;
ALTER TABLE conta_receber_recebimento DROP CONSTRAINT ck_recebimento_origem_banco;
ALTER TABLE conta_receber_recebimento ADD CONSTRAINT ck_recebimento_origem CHECK (origem IN ('BANCO', 'CREDITO_CLIENTE', 'INFINITEPAY', 'DESCONTO'));
ALTER TABLE conta_receber_recebimento ADD CONSTRAINT ck_recebimento_origem_banco CHECK (
    (origem IN ('BANCO', 'INFINITEPAY') AND banco_id IS NOT NULL AND forma_pagamento_id IS NOT NULL)
    OR (origem IN ('CREDITO_CLIENTE', 'DESCONTO') AND banco_id IS NULL AND forma_pagamento_id IS NULL)
);
ALTER TABLE conta_receber_recebimento ADD CONSTRAINT ck_recebimento_valor_total CHECK (
    (origem = 'DESCONTO' AND valor_total = 0) OR (origem <> 'DESCONTO' AND valor_total > 0)
);

-- pagamentos: ganham a coluna origem (padrão BANCO) e passam a aceitar banco/forma nulos só na origem DESCONTO
ALTER TABLE conta_pagar_pagamento ADD COLUMN origem VARCHAR(20) NOT NULL DEFAULT 'BANCO';
ALTER TABLE conta_pagar_pagamento ADD CONSTRAINT ck_pagamento_origem CHECK (origem IN ('BANCO', 'DESCONTO'));
ALTER TABLE conta_pagar_pagamento ALTER COLUMN banco_id DROP NOT NULL;
ALTER TABLE conta_pagar_pagamento ALTER COLUMN forma_pagamento_id DROP NOT NULL;
ALTER TABLE conta_pagar_pagamento ADD CONSTRAINT ck_pagamento_origem_banco CHECK (
    (origem = 'BANCO' AND banco_id IS NOT NULL AND forma_pagamento_id IS NOT NULL)
    OR (origem = 'DESCONTO' AND banco_id IS NULL AND forma_pagamento_id IS NULL AND valor_total = 0)
);
CREATE INDEX idx_conta_pagar_pagamento_origem ON conta_pagar_pagamento (origem);

-- permissões novas (somente o perfil ADMIN; relogar após conceder)
INSERT INTO perfis_permissoes (perfil_id, permissao)
SELECT p.id, perm.nome
FROM perfis p
CROSS JOIN (VALUES ('CONTA_RECEBER_DESCONTO_TOTAL'), ('CONTA_PAGAR_DESCONTO_TOTAL')) AS perm (nome)
WHERE p.nome = 'ADMIN';
