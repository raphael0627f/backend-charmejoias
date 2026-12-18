package com.manager.app.configuracao;

import com.manager.app.shared.exception.handler.RestExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// módulo desligado em app.modulos.*: 404 genérico (sem revelar que o módulo existe); ligado: funciona normalmente
class ModuloAtivoTest {

    @RestController
    @RequestMapping("/rota-a")
    @ModuloAtivo(Modulo.PEDIDOS)
    static class DoModuloController {
        @GetMapping
        public String listar() {
            return "ok";
        }
    }

    @RestController
    @RequestMapping("/rota-b")
    static class MistoController {
        @GetMapping("/livre")
        public String livre() {
            return "ok";
        }

        @GetMapping("/backup")
        @ModuloAtivo(Modulo.BACKUP)
        public String doBackup() {
            return "ok";
        }
    }

    private MockMvc mvc(ConfiguracaoEmpresaProperties config) {
        return MockMvcBuilders.standaloneSetup(new DoModuloController(), new MistoController())
                .setControllerAdvice(new RestExceptionHandler())
                .addInterceptors(new ModuloAtivoInterceptor(config)).build();
    }

    @Test
    void moduloLigadoResponde() throws Exception {
        mvc(ConfiguracaoTestes.padrao()).perform(get("/rota-a")).andExpect(status().isOk());
    }

    @Test
    void moduloDesligadoResponde404SemRevelarOModulo() throws Exception {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.padrao();
        config.getModulos().setPedidos(false);
        String corpo = mvc(config).perform(get("/rota-a")).andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(corpo).contains("Recurso não encontrado.").doesNotContainIgnoringCase("pedido").doesNotContainIgnoringCase("módulo");
    }

    @Test
    void anotacaoNoMetodoDesligaSoAquelaRota() throws Exception {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.padrao();
        config.getModulos().setBackup(false);
        MockMvc mvc = mvc(config);
        mvc.perform(get("/rota-b/livre")).andExpect(status().isOk());
        mvc.perform(get("/rota-b/backup")).andExpect(status().isNotFound());
        mvc.perform(get("/rota-a")).andExpect(status().isOk());
    }

    @Test
    void cadaModuloTemChaveEPropriedadePropria() {
        ConfiguracaoEmpresaProperties config = ConfiguracaoTestes.padrao();
        for (Modulo modulo : Modulo.values()) {
            assertThat(config.getModulos().ativo(modulo)).as(modulo.name()).isEqualTo(modulo != Modulo.JOIAS);
        }
        assertThat(Modulo.JOIAS.chave()).isEqualTo("joias");
        config.getModulos().setPlanejadorRota(false);
        assertThat(config.getModulos().ativo(Modulo.PLANEJADOR_ROTA)).isFalse();
        assertThat(config.getModulos().ativo(Modulo.FLUXO_CAIXA)).isTrue();
        assertThat(Modulo.PLANEJADOR_ROTA.chave()).isEqualTo("planejadorRota");
    }

    // Acerto Joias: módulo desligado por padrão (404 genérico) e ligado por configuração (perfil beijo)
    @Test
    void acertoJoiaFicaOcultoComOModuloJoiasDesligadoEResponde200QuandoLigado() throws Exception {
        var service = org.mockito.Mockito.mock(com.manager.app.acertojoia.AcertoJoiaService.class);
        org.mockito.Mockito.when(service.gerarRelatorio(1L)).thenReturn(new byte[]{1});
        var mapper = org.mockito.Mockito.mock(com.manager.app.acertojoia.AcertoJoiaMapper.class);
        var controller = new com.manager.app.acertojoia.AcertoJoiaController(service, mapper);

        ConfiguracaoEmpresaProperties desligado = ConfiguracaoTestes.padrao();
        assertThat(desligado.getModulos().ativo(Modulo.JOIAS)).isFalse();
        for (String rota : new String[]{"/acertos-joia", "/acertos-joia/1", "/acertos-joia/1/relatorio", "/acertos-joia/1/relatorio-final"}) {
            MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new RestExceptionHandler())
                    .addInterceptors(new ModuloAtivoInterceptor(desligado)).build()
                    .perform(get(rota)).andExpect(status().isNotFound());
        }

        ConfiguracaoEmpresaProperties ligado = ConfiguracaoTestes.comPerfil("beijo");
        assertThat(ligado.getModulos().ativo(Modulo.JOIAS)).isTrue();
        MockMvcBuilders.standaloneSetup(controller).setCustomArgumentResolvers(new org.springframework.data.web.PageableHandlerMethodArgumentResolver()).setControllerAdvice(new RestExceptionHandler())
                .addInterceptors(new ModuloAtivoInterceptor(ligado)).build()
                .perform(get("/acertos-joia/1/relatorio")).andExpect(status().isOk());
    }
}
