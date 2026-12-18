package com.manager.app.configuracao;

import java.util.List;

// resposta pública (sem login) de GET /configuracao-empresa: nenhum segredo, e-mail ou dado pessoal
public record ConfiguracaoEmpresaDTO(Empresa empresa, Marca marca, Modulos modulos, Regras regras, List<ImpressoConsignacao> impressosConsignacao, List<Link> links) {

    public record Empresa(String nome, String nomeCurto, String segmento) {
    }

    public record Marca(String corPrimaria, String tituloAba, String descricao, String logoUrl, String iconeUrl) {
    }

    public record Modulos(boolean pedidos, boolean agenda, boolean planejadorRota, boolean fluxoCaixa, boolean financeiro, boolean infinitepay,
                          boolean notaFiscal, boolean spc, boolean montagem, boolean mostruario, boolean indicadores, boolean backup) {
    }

    public record Regras(String ncmPadrao, String unidadePadrao, boolean referenciaObrigatoriaEmVariavel) {
    }

    public record ImpressoConsignacao(String tipo, String rotulo) {
    }

    public record Link(String rotulo, String url) {
    }
}
