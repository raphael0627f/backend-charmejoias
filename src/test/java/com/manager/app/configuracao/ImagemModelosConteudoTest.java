package com.manager.app.configuracao;

import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.etiqueta.EtiquetaService;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.usuario.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// rota de conteúdo das imagens de cabeçalho/rodapé de impresso e de etiqueta (miniatura na tela): banco > arquivo, ETag/304, 404
class ImagemModelosConteudoTest {

    @TempDir
    Path pasta;

    private ConfiguracaoModelosAdminService service(ConfiguracaoImagemService imagens) {
        var resolver = ConfiguracaoEmpresaResolver.soArquivo(ConfiguracaoTestes.padrao());
        var s = new ConfiguracaoModelosAdminService(mock(JdbcTemplate.class), resolver, imagens, mock(UsuarioRepository.class), mock(EtiquetaService.class), mock(ConsignacaoService.class));
        ReflectionTestUtils.setField(s, "relatorioPath", pasta.toString());
        return s;
    }

    @Test
    void impressoUsaBancoDepoisArquivoEDepoisNada() throws Exception {
        var imagens = mock(ConfiguracaoImagemService.class);
        when(imagens.doBancoPorChave(anyString())).thenReturn(Optional.empty());
        var s = service(imagens);
        assertThat(s.conteudoImagemImpresso("PADRAO", "cabecalho")).isEmpty();

        byte[] arquivo = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
        Files.write(pasta.resolve("cabecalhoCharme.png"), arquivo);
        var doArquivo = s.conteudoImagemImpresso("padrao", "cabecalho").orElseThrow();
        assertThat(doArquivo.conteudo()).isEqualTo(arquivo);
        assertThat(doArquivo.tipo()).isEqualTo("image/png");
        assertThat(doArquivo.etag()).hasSize(64);

        byte[] enviada = {1, 2, 3};
        when(imagens.doBancoPorChave("imagens.impresso.PADRAO.cabecalho")).thenReturn(Optional.of(new ConfiguracaoImagemService.Imagem(enviada, "image/jpeg", "abc", 1, 1, 3, null, null)));
        var doBanco = s.conteudoImagemImpresso("PADRAO", "cabecalho").orElseThrow();
        assertThat(doBanco.conteudo()).isEqualTo(enviada);
        assertThat(doBanco.tipo()).isEqualTo("image/jpeg");
        assertThat(doBanco.etag()).isEqualTo("abc");

        assertThatThrownBy(() -> s.conteudoImagemImpresso("OUTRO", "cabecalho")).isInstanceOf(ObjetoNaoEncontradoException.class);
        assertThatThrownBy(() -> s.conteudoImagemImpresso("PADRAO", "../x")).isInstanceOf(ObjetoNaoEncontradoException.class);
    }

    @Test
    void etiquetaDevolveBancoOuArquivoDoProjetoComEtag() {
        var imagens = mock(ConfiguracaoImagemService.class);
        when(imagens.doBancoPorChave(anyString())).thenReturn(Optional.empty());
        var s = service(imagens);
        var doArquivo = s.conteudoImagemEtiqueta("ROUPA1", "logo").orElseThrow();
        assertThat(doArquivo.tipo()).isEqualTo("image/png");
        assertThat(doArquivo.etag()).hasSize(64);
    }

    @Test
    void rotaDevolveContentTypeEtagCacheEResponde304() throws Exception {
        var imagens = mock(ConfiguracaoImagemService.class);
        byte[] enviada = {1, 2, 3};
        when(imagens.doBancoPorChave(anyString())).thenReturn(Optional.empty());
        when(imagens.doBancoPorChave("imagens.impresso.JOIAS.rodape")).thenReturn(Optional.of(new ConfiguracaoImagemService.Imagem(enviada, "image/png", "abc123", 1, 1, 3, null, null)));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ConfiguracaoModelosAdminController(service(imagens))).build();
        mvc.perform(get("/configuracao-empresa/admin/impressos/JOIAS/imagens/rodape/conteudo"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(enviada))
                .andExpect(header().string("ETag", "\"abc123\""))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-cache")))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("private")));
        mvc.perform(get("/configuracao-empresa/admin/impressos/JOIAS/imagens/rodape/conteudo").header("If-None-Match", "\"abc123\""))
                .andExpect(status().isNotModified());
        // sem imagem no banco nem no arquivo: 404
        mvc.perform(get("/configuracao-empresa/admin/impressos/PADRAO/imagens/cabecalho/conteudo")).andExpect(status().isNotFound());
        // etiqueta: arquivo do projeto como fallback
        mvc.perform(get("/configuracao-empresa/admin/etiquetas/ROUPA1/imagens/logo/conteudo")).andExpect(status().isOk()).andExpect(header().exists("ETag"));
    }

    @Test
    void permissaoDaRota() {
        assertThat(ConfiguracaoModelosAdminController.class.getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class).value())
                .isEqualTo("hasAuthority('CONFIGURACAO_EMPRESA_GERENCIAR')");
    }
}
