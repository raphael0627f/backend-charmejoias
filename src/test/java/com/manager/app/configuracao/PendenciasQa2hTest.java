package com.manager.app.configuracao;

import com.manager.app.etiqueta.EtiquetaService;
import com.manager.app.etiqueta.dto.EtiquetaProdutoDTO;
import com.manager.app.etiqueta.dto.EtiquetaRequestDTO;
import com.manager.app.produto.ProdutoService;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoExistenteException;
import com.manager.app.usuario.UsuarioRepository;
import com.manager.app.usuario.UsuarioValidation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// pendências do QA da etapa 2H (B1, B2, B4, B5 e login indisponível)
class PendenciasQa2hTest {

    @Test
    void cacheDaConfiguracaoDuraVinteSegundos() {
        assertThat(TimeUnit.NANOSECONDS.toSeconds(ConfiguracaoEmpresaResolver.TTL_NANOS)).isEqualTo(20);
    }

    @Test
    void textosDaMarcaRecusamMarcacaoHtml() {
        for (ChaveConfiguracao chave : ChaveConfiguracao.values()) {
            if (chave.grupo() != ChaveConfiguracao.Grupo.MARCA || chave.tipo() != ChaveConfiguracao.Tipo.TEXTO) continue;
            assertThat(chave.valido("<b>x</b>")).as(chave.name()).isFalse();
            assertThat(chave.valido("a > b")).as(chave.name()).isFalse();
            assertThat(chave.valido("Loja & Cia")).as(chave.name()).isTrue();
            assertThat(chave.mensagemInvalido()).contains("< ou >");
        }
    }

    @Test
    void esquemaDoLinkEhGravadoEmMinusculas() {
        assertThat(ConfiguracaoLinkService.validarUrl("HTTPS://Exemplo.com/Caminho")).isEqualTo("https://Exemplo.com/Caminho");
    }

    @Test
    void loginEmUsoTemSempreAMesmaMensagemSemRepetirOLogin() {
        UsuarioRepository repo = mock(UsuarioRepository.class);
        when(repo.existsByUsuario(any())).thenReturn(true);
        when(repo.existsByUsuarioAndIdNot(any(), any())).thenReturn(true);
        var validacao = new UsuarioValidation(repo);
        String esperado = "Login indisponível. Informe outro nome de usuário.";
        assertThatThrownBy(() -> validacao.usuarioExistenteCreate("comum")).isInstanceOf(ObjetoExistenteException.class).hasMessage(esperado);
        assertThatThrownBy(() -> validacao.usuarioExistenteCreate("outro")).hasMessage(esperado);
        assertThatThrownBy(() -> validacao.usuarioExistenteUpdate("comum", UUID.randomUUID())).hasMessage(esperado);
    }

    @Test
    void etiquetaSemProdutoEh400ENaoErroDeBanco() {
        var service = new EtiquetaService(mock(ProdutoService.class), ConfiguracaoTestes.padrao());
        var pedido = new EtiquetaRequestDTO();
        pedido.setInicio(1);
        var item = new EtiquetaProdutoDTO();
        item.setQuantidade(1);
        pedido.setProdutos(List.of(item));
        assertThatThrownBy(() -> service.gerarRelatorio(pedido)).isInstanceOf(ItemInvalidoException.class).hasMessage("Informe o produto de cada etiqueta.");
        pedido.setProdutos(null);
        assertThatThrownBy(() -> service.gerarRelatorio(pedido)).isInstanceOf(ItemInvalidoException.class);
    }
}
