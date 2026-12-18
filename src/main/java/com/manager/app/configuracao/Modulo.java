package com.manager.app.configuracao;

// módulos opcionais do sistema; a chave de cada um (propriedade app.modulos.<chave> e campo do JSON da configuração) é o nome em camelCase
public enum Modulo {
    PEDIDOS("pedidos"),
    AGENDA("agenda"),
    PLANEJADOR_ROTA("planejadorRota"),
    FLUXO_CAIXA("fluxoCaixa"),
    FINANCEIRO("financeiro"),
    INFINITEPAY("infinitepay"),
    NOTA_FISCAL("notaFiscal"),
    SPC("spc"),
    MONTAGEM("montagem"),
    MOSTRUARIO("mostruario"),
    INDICADORES("indicadores"),
    BACKUP("backup"),
    JOIAS("joias");

    private final String chave;

    Modulo(String chave) {
        this.chave = chave;
    }

    public String chave() {
        return chave;
    }
}
