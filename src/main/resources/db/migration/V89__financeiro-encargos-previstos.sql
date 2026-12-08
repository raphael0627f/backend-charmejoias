-- juros, multa e desconto previstos no título (valores digitados; só o principal abate o saldo) e composição gravada no link de pagamento
alter table conta_receber
    add column if not exists juros_previsto numeric(15, 2) not null default 0,
    add column if not exists multa_prevista numeric(15, 2) not null default 0,
    add column if not exists desconto_previsto numeric(15, 2) not null default 0;

alter table conta_receber drop constraint if exists ck_conta_receber_previstos;
alter table conta_receber add constraint ck_conta_receber_previstos
    check (juros_previsto >= 0 and multa_prevista >= 0 and desconto_previsto >= 0);

alter table conta_pagar
    add column if not exists juros_previsto numeric(15, 2) not null default 0,
    add column if not exists multa_prevista numeric(15, 2) not null default 0,
    add column if not exists desconto_previsto numeric(15, 2) not null default 0;

alter table conta_pagar drop constraint if exists ck_conta_pagar_previstos;
alter table conta_pagar add constraint ck_conta_pagar_previstos
    check (juros_previsto >= 0 and multa_prevista >= 0 and desconto_previsto >= 0);

-- valor_principal nulo = link anterior a esta versão (o valor inteiro é principal)
alter table conta_receber_link_pagamento
    add column if not exists valor_principal numeric(15, 2),
    add column if not exists juros numeric(15, 2) not null default 0,
    add column if not exists multa numeric(15, 2) not null default 0,
    add column if not exists desconto numeric(15, 2) not null default 0;

alter table conta_receber_link_pagamento drop constraint if exists ck_link_pagamento_composicao;
alter table conta_receber_link_pagamento add constraint ck_link_pagamento_composicao
    check (juros >= 0 and multa >= 0 and desconto >= 0 and (valor_principal is null or valor_principal > 0));
