package com.manager.app.configuracao;

import java.util.List;

// resposta pública (sem login) de GET /configuracao-empresa: nenhum segredo, e-mail, dado pessoal ou URL interna
public record ConfiguracaoEmpresaDTO(Empresa empresa, Marca marca, Modulos modulos, Regras regras, List<ImpressoConsignacao> impressosConsignacao,
                                   Etiquetas etiquetas) {

    public record Empresa(String nome, String nomeCurto, String segmento) {
    }

    public record Marca(String corPrimaria, String tituloAba, String descricao, String logoUrl, String iconeUrl,
                       String corPrimariaEscura, String corSecundaria, String faviconUrl) {
    }

    public record Modulos(boolean pedidos, boolean agenda, boolean planejadorRota, boolean fluxoCaixa, boolean financeiro, boolean infinitepay,
                          boolean notaFiscal, boolean spc, boolean montagem, boolean mostruario, boolean indicadores, boolean backup, boolean joias) {
    }

    public record Etiquetas(String modeloPadrao, List<ModeloEtiqueta> modelos) {
    }

    public record ModeloEtiqueta(String id, String rotulo, boolean usaTamanho) {
    }

    public record Regras(String ncmPadrao, String unidadePadrao, boolean referenciaObrigatoriaEmVariavel, boolean datasConsignacaoObrigatorias,
                         boolean mostrarDataPreAcertoNaConsignacao, boolean mostrarPreAcertoNoAcerto, boolean impressoMostraDataCriacao,
                         boolean etiquetaImprimeReferencia, boolean permitirProdutosExtras) {
    }

    public record ImpressoConsignacao(String tipo, String rotulo) {
    }

    // fora da resposta pública: só em GET /configuracao-empresa/links (exige login), porque as URLs são internas da empresa
    public record Link(String rotulo, String url) {
    }
}
