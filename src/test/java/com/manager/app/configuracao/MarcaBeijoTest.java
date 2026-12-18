package com.manager.app.configuracao;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import static org.assertj.core.api.Assertions.assertThat;

// Etapa 2F: a identidade visual da Beijo vem só do perfil (configuração); os arquivos existem e a Charme não muda
class MarcaBeijoTest {

    private static final byte[] ASSINATURA_PNG = {(byte) 0x89, 'P', 'N', 'G'};

    private static ConfiguracaoEmpresaService servico(String perfil) {
        var props = perfil == null ? ConfiguracaoTestes.padrao() : ConfiguracaoTestes.comPerfil(perfil);
        return new ConfiguracaoEmpresaService(props, new DefaultResourceLoader());
    }

    @Test
    void perfilBeijoExpoeCoresEImagensProprias() {
        var s = servico("beijo");
        var marca = s.obter().marca();
        assertThat(marca.corPrimaria()).isEqualTo("#ff0a5e");
        assertThat(marca.corPrimariaEscura()).isEqualTo("#e8004f");
        assertThat(marca.corSecundaria()).isEqualTo("#90573f");
        assertThat(marca.faviconUrl()).isEqualTo("/configuracao-empresa/favicon");
        for (var imagem : new java.util.Optional[]{s.logo(), s.icone(), s.favicon()}) {
            assertThat(imagem).isPresent();
            var i = (ConfiguracaoEmpresaService.Imagem) imagem.get();
            assertThat(i.tipo()).isEqualTo("image/png");
            assertThat(java.util.Arrays.copyOf(i.conteudo(), 4)).isEqualTo(ASSINATURA_PNG);
        }
        // as imagens da Beijo são diferentes das da Charme
        assertThat(s.logo().get().conteudo()).isNotEqualTo(servico(null).logo().get().conteudo());
        assertThat(s.favicon().get().conteudo()).isNotEqualTo(servico(null).icone().get().conteudo());
    }

    @Test
    void configuracaoPadraoDaCharmeNaoMuda() {
        var s = servico(null);
        var marca = s.obter().marca();
        assertThat(marca.corPrimaria()).isEqualTo("#d4af37");
        assertThat(marca.corPrimariaEscura()).isEqualTo("#7A5C00");
        assertThat(marca.corSecundaria()).isNull();
        // sem favicon configurado, o favicon é o próprio ícone da marca
        assertThat(s.favicon().get().conteudo()).isEqualTo(s.icone().get().conteudo());
    }
}
