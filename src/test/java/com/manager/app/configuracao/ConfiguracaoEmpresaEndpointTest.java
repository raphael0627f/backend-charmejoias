package com.manager.app.configuracao;

import com.manager.app.auth.AccessTokenRevogadoRepository;
import com.manager.app.security.JwtAuthenticationFilter;
import com.manager.app.security.JwtService;
import com.manager.app.security.SecurityConfig;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;

// com a cadeia de segurança real: a configuração é pública (só GET) e não traz segredos; o resto continua exigindo login
@SpringJUnitWebConfig(classes = ConfiguracaoEmpresaEndpointTest.Config.class)
class ConfiguracaoEmpresaEndpointTest {

    @RestController
    static class OutraRotaController {
        @GetMapping("/rota-protegida")
        public String rota() {
            return "ok";
        }
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, ConfiguracaoEmpresaController.class, ConfiguracaoEmpresaService.class, OutraRotaController.class})
    static class Config {
        @Bean
        JwtAuthenticationFilter jwtAuthenticationFilter() {
            // autentica quem envia o cabeçalho X-Teste-Login (no lugar do JWT real); sem ele, segue anônimo
            return new JwtAuthenticationFilter(mock(JwtService.class), mock(AccessTokenRevogadoRepository.class)) {
                @Override
                protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response,
                                                jakarta.servlet.FilterChain chain) throws jakarta.servlet.ServletException, java.io.IOException {
                    if (request.getHeader("X-Teste-Login") != null) {
                        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("usuario", null,
                                        request.getHeader("X-Teste-Autoridade") == null ? java.util.List.of()
                                                : java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(request.getHeader("X-Teste-Autoridade")))));
                    }
                    chain.doFilter(request, response);
                }
            };
        }

        // a leitura dos links vem da tabela; aqui o serviço devolve 8 links fictícios, para exercitar só a segurança e o contrato
        @Bean
        ConfiguracaoLinkService configuracaoLinkService() {
            ConfiguracaoLinkService s = mock(ConfiguracaoLinkService.class);
            org.mockito.Mockito.when(s.visiveis()).thenReturn(java.util.stream.IntStream.range(0, 8)
                    .mapToObj(i -> new ConfiguracaoEmpresaDTO.Link(i == 0 ? "Encomendas" : "Link " + i, "https://exemplo.test/" + i)).toList());
            return s;
        }

        @Bean
        ConfiguracaoEmpresaProperties configuracaoEmpresaProperties() {
            return ConfiguracaoTestes.padrao();
        }
    }

    @Autowired
    WebApplicationContext contexto;

    MockMvc mvc;

    @BeforeEach
    void montar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).addFilters(contexto.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @Test
    void semLoginDevolveAConfiguracaoDoContrato() throws Exception {
        mvc.perform(get("/configuracao-empresa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.empresa.nome").value("Charme Joias"))
                .andExpect(jsonPath("$.empresa.nomeCurto").value("Charme"))
                .andExpect(jsonPath("$.empresa.segmento").value("semijoias"))
                .andExpect(jsonPath("$.marca.corPrimaria").value("#d4af37"))
                .andExpect(jsonPath("$.marca.tituloAba").value("ERP Manager"))
                .andExpect(jsonPath("$.marca.descricao").value("Gestão de consignações, pedidos e acertos"))
                .andExpect(jsonPath("$.marca.logoUrl").value("/configuracao-empresa/logo"))
                .andExpect(jsonPath("$.marca.iconeUrl").value("/configuracao-empresa/icone"))
                .andExpect(jsonPath("$.marca.faviconUrl").value("/configuracao-empresa/favicon"))
                .andExpect(jsonPath("$.marca.corPrimariaEscura").value("#7A5C00"))
                .andExpect(jsonPath("$.marca.corSecundaria").doesNotExist())
                .andExpect(jsonPath("$.modulos.pedidos").value(true))
                .andExpect(jsonPath("$.modulos.planejadorRota").value(true))
                .andExpect(jsonPath("$.modulos.fluxoCaixa").value(true))
                .andExpect(jsonPath("$.modulos.notaFiscal").value(true))
                .andExpect(jsonPath("$.modulos.backup").value(true))
                .andExpect(jsonPath("$.modulos.joias").value(false))
                .andExpect(jsonPath("$.regras.ncmPadrao").value("71171900"))
                .andExpect(jsonPath("$.regras.unidadePadrao").value(""))
                .andExpect(jsonPath("$.regras.referenciaObrigatoriaEmVariavel").value(true))
                .andExpect(jsonPath("$.regras.datasConsignacaoObrigatorias").value(true))
                .andExpect(jsonPath("$.regras.etiquetaImprimeReferencia").value(false))
                .andExpect(jsonPath("$.regras.permitirProdutosExtras").value(false))
                .andExpect(jsonPath("$.etiquetas.modeloPadrao").value("ANEL"))
                .andExpect(jsonPath("$.etiquetas.modelos.length()").value(2))
                .andExpect(jsonPath("$.etiquetas.modelos[0].id").value("BRINCO"))
                .andExpect(jsonPath("$.etiquetas.modelos[0].rotulo").value("Brinco"))
                .andExpect(jsonPath("$.etiquetas.modelos[0].usaTamanho").value(false))
                .andExpect(jsonPath("$.etiquetas.modelos[0].relatorio").doesNotExist())
                .andExpect(jsonPath("$.regras.mostrarDataPreAcertoNaConsignacao").value(true))
                .andExpect(jsonPath("$.regras.mostrarPreAcertoNoAcerto").value(true))
                .andExpect(jsonPath("$.regras.impressoMostraDataCriacao").value(false))
                .andExpect(jsonPath("$.impressosConsignacao", hasSize(2)))
                .andExpect(jsonPath("$.impressosConsignacao[0].tipo").value("PADRAO"))
                .andExpect(jsonPath("$.impressosConsignacao[0].rotulo").value("Charme Jóias"))
                .andExpect(jsonPath("$.impressosConsignacao[1].tipo").value("JOIAS"))
                .andExpect(jsonPath("$.impressosConsignacao[1].rotulo").value("Beijo Semi-Joias"))
                .andExpect(jsonPath("$.links").doesNotExist())
                // somente rótulo e tipo: nada de arquivos de impresso, caminhos, senhas ou segredos
                .andExpect(content().string(not(containsString("cabecalho"))))
                .andExpect(content().string(not(containsString("jasper"))))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString("secret"))))
                .andExpect(content().string(not(containsString("senha"))))
                // URLs internas só em /configuracao-empresa/links, com login
                .andExpect(content().string(not(containsString("docs.google"))))
                .andExpect(content().string(not(containsString("\"links\""))))
                .andExpect(content().string(not(containsString("hostgator"))));
    }

    @Test
    void imagensDaMarcaSaemSemLogin() throws Exception {
        mvc.perform(get("/configuracao-empresa/logo")).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        mvc.perform(get("/configuracao-empresa/icone")).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        // favicon padrão da Charme: o mesmo arquivo .ico que o front usava, servido como image/x-icon
        mvc.perform(get("/configuracao-empresa/favicon")).andExpect(status().isOk()).andExpect(content().contentType("image/x-icon"));
    }

    @Test
    void linksExigemLoginEComLoginDevolveALista() throws Exception {
        mvc.perform(get("/configuracao-empresa/links")).andExpect(status().isUnauthorized());
        // logado mas sem LINKS_VISUALIZAR/LINKS_GERENCIAR: 403
        mvc.perform(get("/configuracao-empresa/links").header("X-Teste-Login", "sim")).andExpect(status().isForbidden());
        mvc.perform(get("/configuracao-empresa/links").header("X-Teste-Login", "sim").header("X-Teste-Autoridade", "CLIENTE_GERENCIAR")).andExpect(status().isForbidden());
        mvc.perform(get("/configuracao-empresa/links").header("X-Teste-Login", "sim").header("X-Teste-Autoridade", "LINKS_GERENCIAR")).andExpect(status().isOk());
        mvc.perform(get("/configuracao-empresa/links").header("X-Teste-Login", "sim").header("X-Teste-Autoridade", "LINKS_VISUALIZAR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[0].rotulo").value("Encomendas"))
                .andExpect(jsonPath("$[0].url").value(org.hamcrest.Matchers.startsWith("http")));
    }

    @Test
    void somenteLeituraEOutrasRotasContinuamProtegidas() throws Exception {
        mvc.perform(post("/configuracao-empresa")).andExpect(status().isUnauthorized());
        mvc.perform(get("/rota-protegida")).andExpect(status().isUnauthorized());
    }
}
