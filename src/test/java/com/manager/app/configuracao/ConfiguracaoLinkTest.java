package com.manager.app.configuracao;

import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// etapa 2H, fatia E: validação dos links e permissões exigidas pelas rotas
class ConfiguracaoLinkTest {

    @Test
    void aceitaSomenteHttpsCompleto() {
        assertThat(ConfiguracaoLinkService.urlValida("https://exemplo.com.br/pagina?x=1#a")).isTrue();
        assertThat(ConfiguracaoLinkService.urlValida("HTTPS://exemplo.com:2096")).isTrue();
        assertThat(ConfiguracaoLinkService.urlValida("http://exemplo.com.br")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("javascript:alert(1)")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("JaVaScRiPt:alert(1)")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("data:text/html;base64,AAAA")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("//exemplo.com")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("ftp://exemplo.com")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("https://")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("https:///caminho")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("https://usuario:senha@exemplo.com")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("https://exemplo.com/a b")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("https://exemplo.com/\n")).isTrue(); // espaços nas pontas são aparados
        assertThat(ConfiguracaoLinkService.urlValida("https://exemplo.com/a\nb")).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("https://exemplo.com/" + "a".repeat(500))).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida(null)).isFalse();
        assertThat(ConfiguracaoLinkService.urlValida("")).isFalse();
    }

    @Test
    void mensagensDeValidacao() {
        assertThat(ConfiguracaoLinkService.validarUrl("  https://exemplo.com  ")).isEqualTo("https://exemplo.com");
        assertThatThrownBy(() -> ConfiguracaoLinkService.validarUrl("http://exemplo.com")).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("https://");
        assertThatThrownBy(() -> ConfiguracaoLinkService.validarUrl(" ")).hasMessage("Informe o endereço do link.");
        assertThatThrownBy(() -> ConfiguracaoLinkService.validarRotulo(null)).hasMessage("Informe o rótulo do link.");
        assertThatThrownBy(() -> ConfiguracaoLinkService.validarRotulo("x".repeat(81))).hasMessageContaining("80");
        assertThatThrownBy(() -> ConfiguracaoLinkService.validarRotulo("a\u0000b")).isInstanceOf(ItemInvalidoException.class);
        assertThat(ConfiguracaoLinkService.validarRotulo("  Pesquisa CPF ")).isEqualTo("Pesquisa CPF");
    }

    @Test
    void permissoesDasRotas() throws Exception {
        var leitura = ConfiguracaoEmpresaController.class.getMethod("links").getAnnotation(PreAuthorize.class).value();
        assertThat(leitura).contains("LINKS_VISUALIZAR").contains("LINKS_GERENCIAR");
        assertThat(ConfiguracaoLinkAdminController.class.getAnnotation(PreAuthorize.class).value()).isEqualTo("hasAuthority('LINKS_GERENCIAR')");
    }
}
