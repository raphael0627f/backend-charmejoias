package com.manager.app.configuracao;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// leitura da configuração padrão (application.properties): os valores atuais da Charme, sem alterar nada para ela
class ConfiguracaoEmpresaPropertiesTest {

    private final ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.padrao();

    @Test
    void empresaEMarcaPadrao() {
        assertThat(config.getEmpresa().getNome()).isEqualTo("Charme Joias");
        assertThat(config.getEmpresa().getNomeCurto()).isEqualTo("Charme");
        assertThat(config.getEmpresa().getSegmento()).isEqualTo("semijoias");
        assertThat(config.getMarca().getCorPrimaria()).isEqualTo("#d4af37");
        assertThat(config.getMarca().getCorPrimariaEscura()).isEqualTo("#7A5C00");
        assertThat(config.getMarca().getTituloAba()).isEqualTo("ERP Manager");
        assertThat(config.getMarca().getCorSecundaria()).isNullOrEmpty();
        assertThat(config.getMarca().getFavicon()).isEqualTo("classpath:/images/favicon_charme.ico");
        assertThat(config.getMarca().getDescricao()).isEqualTo("Gestão de consignações, pedidos e acertos");
    }

    @Test
    void todosOsModulosLigadosPorPadrao() {
        for (Modulo modulo : Modulo.values()) {
            // todos ligados, exceto o Acerto Joias (desligado por padrão; ligado no perfil beijo)
            assertThat(config.getModulos().ativo(modulo)).as(modulo.name()).isEqualTo(modulo != Modulo.JOIAS);
        }
        assertThat(ConfiguracaoTestes.comPerfil("beijo").getModulos().ativo(Modulo.JOIAS)).isTrue();
    }

    @Test
    void regrasPadrao() {
        assertThat(config.getRegras().getNcmPadrao()).isEqualTo("71171900");
        assertThat(config.getRegras().getUnidadePadrao()).isEmpty();
        assertThat(config.getRegras().isReferenciaObrigatoriaEmVariavel()).isTrue();
    }

    @Test
    void regrasDeConsignacaoEAcertoPadraoDaCharme() {
        var r = config.getRegras();
        assertThat(r.isDatasConsignacaoObrigatorias()).isTrue();
        assertThat(r.isMostrarDataPreAcertoNaConsignacao()).isTrue();
        assertThat(r.isMostrarPreAcertoNoAcerto()).isTrue();
        assertThat(r.isImpressoMostraDataCriacao()).isFalse();
        assertThat(r.isEtiquetaImprimeReferencia()).isFalse();
        assertThat(r.isPermitirProdutosExtras()).isFalse();
    }

    @Test
    void perfilBeijoTrocaSomenteAsRegrasEAMarca() {
        var beijo = ConfiguracaoTestes.comPerfil("beijo");
        assertThat(beijo.getEmpresa().getNome()).isEqualTo("Beijo");
        assertThat(beijo.getMarca().getCorPrimaria()).isEqualTo("#ff0a5e");
        assertThat(beijo.getMarca().getCorPrimariaEscura()).isEqualTo("#e8004f");
        assertThat(beijo.getMarca().getCorSecundaria()).isEqualTo("#90573f");
        assertThat(beijo.getMarca().getLogo()).isEqualTo("classpath:/images/logo_marca_beijo.png");
        assertThat(beijo.getMarca().getIcone()).isEqualTo("classpath:/images/icone_beijo.png");
        assertThat(beijo.getMarca().getFavicon()).isEqualTo("classpath:/images/favicon_beijo.png");
        assertThat(beijo.getMarca().getLogoRelatorio()).isEqualTo("classpath:/images/logo_beijo.png");
        var r = beijo.getRegras();
        assertThat(r.getNcmPadrao()).isEqualTo("00000000");
        assertThat(r.getUnidadePadrao()).isEqualTo("UN");
        assertThat(r.isReferenciaObrigatoriaEmVariavel()).isTrue();
        assertThat(r.isDatasConsignacaoObrigatorias()).isTrue();
        assertThat(r.isMostrarDataPreAcertoNaConsignacao()).isTrue();
        assertThat(r.isMostrarPreAcertoNoAcerto()).isTrue();
        assertThat(r.isImpressoMostraDataCriacao()).isTrue();
        assertThat(r.isEtiquetaImprimeReferencia()).isTrue();
        assertThat(r.isPermitirProdutosExtras()).isTrue();
        // o que o perfil não menciona continua o padrão
        assertThat(beijo.getImpressos().getConsignacao()).hasSize(2);
        assertThat(beijo.getLinks()).hasSize(8);
    }

    @Test
    void etiquetasPadraoDaCharmeSaoBrincoEAnel() {
        var e = config.getEtiquetas();
        assertThat(e.getModeloPadrao()).isEqualTo("ANEL");
        assertThat(e.getModelos()).extracting(m -> m.getId() + "|" + m.getRotulo() + "|" + m.getRelatorio() + "|" + m.isUsaTamanho())
                .containsExactly("BRINCO|Brinco|relEtiquetaProdutoBrincoCharmeJoias.jasper|false", "ANEL|Anel|relEtiquetaProdutoAnelCharmeJoias.jasper|false");
        // a Charme não envia imagens aos relatórios de etiqueta (como antes)
        assertThat(e.getModelos()).allSatisfy(m -> assertThat(m.getLogo() == null || m.getLogo().isBlank()).isTrue());
    }

    @Test
    void perfilBeijoTrazSeisModelosDeEtiqueta() {
        var e = ConfiguracaoTestes.comPerfil("beijo").getEtiquetas();
        assertThat(e.getModeloPadrao()).isEqualTo("COSMETICO1");
        assertThat(e.getModelos()).extracting(ConfiguracaoEmpresaProperties.ModeloEtiqueta::getId)
                .containsExactly("ANEL", "BRINCO", "ROUPA1", "PIMACO", "COSMETICO1", "COSMETICO2");
        var lingerie = e.getModelos().get(2);
        assertThat(lingerie.getRelatorio()).isEqualTo("relEtiquetaProdutoRoupa1Beijo.jasper");
        assertThat(lingerie.isUsaTamanho()).isTrue();
        assertThat(lingerie.getLogo()).isEqualTo("logo_etiqueta.png");
        assertThat(lingerie.getRodape()).isEqualTo("rodape_etiqueta.png");
        assertThat(lingerie.getInstagram()).isEqualTo("instagram_etiqueta.png");
        assertThat(e.getModelos()).filteredOn(m -> !m.getId().equals("ROUPA1")).allSatisfy(m -> assertThat(m.isUsaTamanho()).isFalse());
    }

    @Test
    void impressosDaConsignacaoNaMesmaOrdemEComOsMesmosArquivosDeHoje() {
        var impressos = config.getImpressos().getConsignacao();
        assertThat(impressos).extracting(ConfiguracaoEmpresaProperties.ImpressoConsignacao::getTipo).containsExactly("PADRAO", "JOIAS");
        assertThat(impressos).extracting(ConfiguracaoEmpresaProperties.ImpressoConsignacao::getRotulo).containsExactly("Charme Jóias", "Beijo Semi-Joias");

        var joias = config.impressoConsignacao("JOIAS");
        assertThat(joias.getCabecalho()).isEqualTo("cabecalhoBeijo.png");
        assertThat(joias.getRodape()).isEqualTo("rodapeBeijo.png");
        assertThat(joias.relatorioPara(false)).isEqualTo("relConsigJoiasNovoBeijo.jasper");
        assertThat(joias.relatorioPara(true)).isEqualTo("relConsigJoiasNovoBeijo.jasper");

        var padrao = config.impressoConsignacao("PADRAO");
        assertThat(padrao.getCabecalho()).isEqualTo("cabecalhoCharme.png");
        assertThat(padrao.getRodape()).isEqualTo("rodapeCharme.png");
        assertThat(padrao.relatorioPara(false)).isEqualTo("relConsigJoiasCharme.jasper");
        assertThat(padrao.relatorioPara(true)).isEqualTo("relConsigJoiasNovoCharme.jasper");
        assertThat(config.impressoConsignacao("OUTRO")).isNull();
    }

    @Test
    void linksPadrao() {
        assertThat(config.getLinks()).hasSize(8);
        assertThat(config.getLinks().get(0).getRotulo()).isEqualTo("Encomendas");
        assertThat(config.getLinks().get(6).getRotulo()).isEqualTo("Pesquisa de satisfação");
        assertThat(config.getLinks()).allSatisfy(l -> assertThat(l.getUrl()).startsWith("http"));
    }
}
