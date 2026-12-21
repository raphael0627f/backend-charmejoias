package com.manager.app.usuario;

import com.manager.app.auth.AccessTokenRevogadoRepository;
import com.manager.app.auth.AuthService;
import com.manager.app.auth.RefreshTokenRepository;
import com.manager.app.auth.SenhaPolitica;
import com.manager.app.auth.dto.TrocarSenhaRequestDTO;
import com.manager.app.security.AcessoNegadoException;
import com.manager.app.security.JwtService;
import com.manager.app.security.RestricaoContaInterceptor;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.shared.exception.handler.RestExceptionHandler;
import com.manager.app.usuario.dto.UsuarioResumoDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Etapa 2H, fatia C: super administrador invisível e protegido, restrição de rotas das contas restritas, troca da senha provisória, bootstrap
class SuperAdminTest {

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    private static void logadoComo(String... autoridades) {
        var a = autoridades.length == 0 ? List.<SimpleGrantedAuthority>of()
                : java.util.Arrays.stream(autoridades).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("alguem", null, a));
    }

    private static Perfil perfil(Long id, String nome, Permissao... permissoes) {
        Perfil p = new Perfil();
        p.setId(id);
        p.setNome(nome);
        p.setPermissoes(new HashSet<>(List.of(permissoes)));
        return p;
    }

    private static Usuario usuario(String login, Perfil perfil, boolean ativo) {
        Usuario u = new Usuario();
        u.setId(UUID.randomUUID());
        u.setUsuario(login);
        u.setPerfil(perfil);
        u.setAtivo(ativo);
        return u;
    }

    // ---- invisibilidade e proteção no UsuarioService ----

    private UsuarioService usuarioService(UsuarioRepository repo, PerfilRepository perfis) {
        return new UsuarioService(repo, perfis, null, mock(UsuarioValidation.class), encoder);
    }

    @Test
    void superAdminEInexistenteParaOsDemaisUsuarios() {
        Usuario superUsuario = usuario("suporte", perfil(9L, SuperAdmin.PERFIL), true);
        UsuarioRepository repo = mock(UsuarioRepository.class);
        when(repo.findById(superUsuario.getId())).thenReturn(Optional.of(superUsuario));
        UsuarioService service = usuarioService(repo, mock(PerfilRepository.class));

        logadoComo("USUARIO_GERENCIAR");
        assertThatThrownBy(() -> service.findById(superUsuario.getId())).isInstanceOf(ObjetoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.deactivate(superUsuario.getId())).isInstanceOf(ObjetoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.activate(superUsuario.getId())).isInstanceOf(ObjetoNaoEncontradoException.class);
        Usuario req = usuario("x", null, true);
        req.setId(superUsuario.getId());
        assertThatThrownBy(() -> service.update(req, null, null)).isInstanceOf(ObjetoNaoEncontradoException.class);
        assertThat(superUsuario.isAtivo()).isTrue();

        // o próprio super administrador (autoridade sintética) enxerga o registro
        logadoComo(SuperAdmin.AUTORIDADE);
        assertThat(service.findById(superUsuario.getId())).isSameAs(superUsuario);
    }

    @Test
    void adminNaoConsegueAtribuirOPerfilSuperAdmin() {
        PerfilRepository perfis = mock(PerfilRepository.class);
        when(perfis.findById(9L)).thenReturn(Optional.of(perfil(9L, SuperAdmin.PERFIL)));
        UsuarioValidation validacao = mock(UsuarioValidation.class);
        UsuarioService service = new UsuarioService(mock(UsuarioRepository.class), perfis, null, validacao, encoder);
        logadoComo("USUARIO_GERENCIAR");
        assertThatThrownBy(() -> service.create(usuario("novo", null, true), "Senha12345", 9L)).isInstanceOf(ObjetoNaoEncontradoException.class)
                .hasMessageContaining("Perfil não encontrado");
    }

    @Test
    void ultimoSuperAdminNaoPodeSerInativadoNemRebaixado() {
        Usuario unico = usuario("suporte", perfil(9L, SuperAdmin.PERFIL), true);
        UsuarioRepository repo = mock(UsuarioRepository.class);
        when(repo.findById(unico.getId())).thenReturn(Optional.of(unico));
        when(repo.countByPerfilNomeAndAtivoTrueAndIdNot(SuperAdmin.PERFIL, unico.getId())).thenReturn(0L);
        UsuarioService service = usuarioService(repo, mock(PerfilRepository.class));
        logadoComo(SuperAdmin.AUTORIDADE);
        assertThatThrownBy(() -> service.deactivate(unico.getId())).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("último super administrador");
        assertThat(unico.isAtivo()).isTrue();

        // havendo outro ativo, pode
        when(repo.countByPerfilNomeAndAtivoTrueAndIdNot(SuperAdmin.PERFIL, unico.getId())).thenReturn(1L);
        service.deactivate(unico.getId());
        assertThat(unico.isAtivo()).isFalse();
    }

    // ---- perfis ----

    private PerfilService perfilService(PerfilRepository repo) {
        return new PerfilService(repo, mock(UsuarioRepository.class), mock(PerfilValidation.class));
    }

    @Test
    void perfilSuperAdminEInexistenteParaOsDemaisENaoEditavelNemRemovivel() {
        Perfil perfilSuper = perfil(9L, SuperAdmin.PERFIL, Permissao.CONFIGURACAO_SISTEMA_GERENCIAR);
        PerfilRepository repo = mock(PerfilRepository.class);
        when(repo.findById(9L)).thenReturn(Optional.of(perfilSuper));
        PerfilService service = perfilService(repo);

        logadoComo("USUARIO_GERENCIAR");
        assertThatThrownBy(() -> service.findById(9L)).isInstanceOf(ObjetoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.delete(9L)).isInstanceOf(ObjetoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.update(perfil(9L, "OUTRO"))).isInstanceOf(ObjetoNaoEncontradoException.class);

        // nem o próprio super administrador altera ou exclui o perfil fixo
        logadoComo(SuperAdmin.AUTORIDADE);
        assertThatThrownBy(() -> service.delete(9L)).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("não pode ser alterado nem excluído");
        assertThatThrownBy(() -> service.update(perfil(9L, "OUTRO"))).isInstanceOf(ItemInvalidoException.class);
        verify(repo, never()).delete(any(Perfil.class));
    }

    @Test
    void nomeSuperAdminEReservadoEPermissaoDoSistemaNaoPodeSerConcedidaPelaTelaDePerfis() {
        PerfilRepository repo = mock(PerfilRepository.class);
        PerfilService service = perfilService(repo);
        logadoComo("USUARIO_GERENCIAR");
        assertThatThrownBy(() -> service.create(perfil(null, "super_admin"))).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("reservado");
        assertThatThrownBy(() -> service.create(perfil(null, "GERENTE", Permissao.CONFIGURACAO_SISTEMA_GERENCIAR))).isInstanceOf(AcessoNegadoException.class);
        service.create(perfil(null, "GERENTE", Permissao.CONFIGURACAO_EMPRESA_GERENCIAR));
        verify(repo).save(any());
    }

    // ---- autoria ----

    @Test
    void superAdminApareceComoSistemaNaAutoriaParaUsuariosComuns() {
        UsuarioResumoMapper mapper = new UsuarioResumoMapperImpl();
        Usuario superUsuario = usuario("suporte", perfil(9L, SuperAdmin.PERFIL), true);
        superUsuario.setPrimeiroNome("Nome Real");
        Usuario comum = usuario("maria", perfil(1L, "ADMIN"), true);
        comum.setPrimeiroNome("Maria");

        logadoComo("USUARIO_GERENCIAR");
        UsuarioResumoDTO oculto = mapper.toResumoDTO(superUsuario);
        assertThat(oculto.getId()).isNull();
        assertThat(oculto.getUsuario()).isEqualTo("Sistema");
        assertThat(oculto.getPrimeiroNome()).isEqualTo("Sistema");
        assertThat(mapper.toResumoDTO(comum).getPrimeiroNome()).isEqualTo("Maria");
        assertThat(mapper.toResumoDTO(null)).isNull();

        logadoComo(SuperAdmin.AUTORIDADE);
        assertThat(mapper.toResumoDTO(superUsuario).getPrimeiroNome()).isEqualTo("Nome Real");
    }

    // ---- rotas permitidas às contas restritas ----

    @RestController
    static class RotasFalsas {
        @GetMapping("/clientes") public String clientes() { return "ok"; }
        @GetMapping("/auth/me") public String me() { return "ok"; }
        @PostMapping("/auth/trocar-senha") public String trocar() { return "ok"; }
        @GetMapping("/configuracao-empresa/admin") public String admin() { return "ok"; }
        @GetMapping("/configuracao-empresa") public String publica() { return "ok"; }
    }

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new RotasFalsas()).setControllerAdvice(new RestExceptionHandler())
                .addInterceptors(new RestricaoContaInterceptor()).build();
    }

    @Test
    void superAdminSoAcessaOPainelESessao() throws Exception {
        logadoComo(SuperAdmin.AUTORIDADE, "CONFIGURACAO_SISTEMA_GERENCIAR");
        mvc().perform(get("/clientes")).andExpect(status().isForbidden());
        mvc().perform(get("/auth/me")).andExpect(status().isOk());
        mvc().perform(get("/configuracao-empresa/admin")).andExpect(status().isOk());
        mvc().perform(get("/configuracao-empresa")).andExpect(status().isOk());
    }

    @Test
    void senhaProvisoriaSoPermiteTrocarSenhaEConsultarASessao() throws Exception {
        logadoComo(RestricaoContaInterceptor.AUTORIDADE_SENHA_PROVISORIA, "CLIENTE_GERENCIAR");
        mvc().perform(get("/clientes")).andExpect(status().isForbidden());
        mvc().perform(get("/configuracao-empresa/admin")).andExpect(status().isForbidden());
        mvc().perform(get("/auth/me")).andExpect(status().isOk());
        mvc().perform(post("/auth/trocar-senha")).andExpect(status().isOk());
    }

    @Test
    void usuarioComumNaoETocado() throws Exception {
        logadoComo("CLIENTE_GERENCIAR");
        mvc().perform(get("/clientes")).andExpect(status().isOk());
    }

    // ---- política e troca de senha ----

    @Test
    void politicaDeSenha() {
        SenhaPolitica.validar("Abcdef12", "admin", SenhaPolitica.MINIMO);
        assertThatThrownBy(() -> SenhaPolitica.validar("curta1", "admin", 8)).hasMessageContaining("no mínimo 8");
        assertThatThrownBy(() -> SenhaPolitica.validar("somenteletras", "admin", 8)).hasMessageContaining("letras e números");
        assertThatThrownBy(() -> SenhaPolitica.validar("12345678", "admin", 8)).hasMessageContaining("letras e números");
        assertThatThrownBy(() -> SenhaPolitica.validar("Admin123", "admin123", 8)).hasMessageContaining("igual ao nome de usuário");
        assertThat(SenhaPolitica.atende("Abcdefghij12", "x", SenhaPolitica.MINIMO_SUPER_ADMIN)).isTrue();
        assertThat(SenhaPolitica.atende("Abcdef12", "x", SenhaPolitica.MINIMO_SUPER_ADMIN)).isFalse();
    }

    private AuthService authService(UsuarioRepository repo, RefreshTokenRepository refresh, JwtService jwt) {
        return new AuthService(mock(AuthenticationManager.class), repo, refresh, mock(AccessTokenRevogadoRepository.class), jwt, encoder);
    }

    @Test
    void trocarSenhaLimpaAMarcaRevogaSessoesEExigeSenhaAtualEPolitica() {
        Usuario admin = usuario("admin", perfil(1L, "ADMIN"), true);
        admin.setSenha(encoder.encode("SenhaInicial1"));
        admin.setSenhaProvisoria(true);
        UsuarioRepository repo = mock(UsuarioRepository.class);
        when(repo.findByUsuario("admin")).thenReturn(Optional.of(admin));
        RefreshTokenRepository refresh = mock(RefreshTokenRepository.class);
        JwtService jwt = mock(JwtService.class);
        when(jwt.gerarAccessToken(admin)).thenReturn(new JwtService.GeneratedToken("tok", "jti", Instant.now().plusSeconds(60)));
        when(jwt.gerarRefreshTokenValue()).thenReturn("ref");
        AuthService service = authService(repo, refresh, jwt);

        var errada = new TrocarSenhaRequestDTO();
        errada.setSenhaAtual("outra");
        errada.setNovaSenha("NovaSenha123");
        assertThatThrownBy(() -> service.trocarSenha("admin", errada)).hasMessage("A senha atual informada não confere.");

        var fraca = new TrocarSenhaRequestDTO();
        fraca.setSenhaAtual("SenhaInicial1");
        fraca.setNovaSenha("abc");
        assertThatThrownBy(() -> service.trocarSenha("admin", fraca)).isInstanceOf(ItemInvalidoException.class);

        var igual = new TrocarSenhaRequestDTO();
        igual.setSenhaAtual("SenhaInicial1");
        igual.setNovaSenha("SenhaInicial1");
        assertThatThrownBy(() -> service.trocarSenha("admin", igual)).hasMessageContaining("diferente da senha atual");
        assertThat(admin.isSenhaProvisoria()).isTrue();

        var ok = new TrocarSenhaRequestDTO();
        ok.setSenhaAtual("SenhaInicial1");
        ok.setNovaSenha("NovaSenha123");
        var resposta = service.trocarSenha("admin", ok);
        assertThat(admin.isSenhaProvisoria()).isFalse();
        assertThat(encoder.matches("NovaSenha123", admin.getSenha())).isTrue();
        assertThat(resposta.isTrocarSenha()).isFalse();
        verify(refresh).revogarTodosDoUsuario(admin);
    }

    // ---- bootstrap ----

    private SuperAdminBootstrap bootstrap(UsuarioRepository repo, PerfilRepository perfis, String login, String senha) {
        return new SuperAdminBootstrap(repo, perfis, encoder, login, senha);
    }

    @Test
    void semVariaveisNaoCriaNada() {
        UsuarioRepository repo = mock(UsuarioRepository.class);
        bootstrap(repo, mock(PerfilRepository.class), "", "").run(mock(ApplicationArguments.class));
        bootstrap(repo, mock(PerfilRepository.class), "suporte", "").run(mock(ApplicationArguments.class));
        verify(repo, never()).save(any());
    }

    @Test
    void criaComHashQuandoNaoExisteSuperAdminEAsVariaveisEstaoDefinidas() {
        UsuarioRepository repo = mock(UsuarioRepository.class);
        PerfilRepository perfis = mock(PerfilRepository.class);
        when(perfis.findByNome(SuperAdmin.PERFIL)).thenReturn(Optional.of(perfil(9L, SuperAdmin.PERFIL)));
        bootstrap(repo, perfis, "suporte", "SenhaSuporte2026x").run(mock(ApplicationArguments.class));
        org.mockito.ArgumentCaptor<Usuario> captor = org.mockito.ArgumentCaptor.forClass(Usuario.class);
        verify(repo).save(captor.capture());
        Usuario criado = captor.getValue();
        assertThat(criado.getUsuario()).isEqualTo("suporte");
        assertThat(criado.getSenha()).isNotEqualTo("SenhaSuporte2026x").startsWith("$2");
        assertThat(encoder.matches("SenhaSuporte2026x", criado.getSenha())).isTrue();
        assertThat(criado.isAtivo()).isTrue();
        assertThat(criado.isSenhaProvisoria()).isFalse();
    }

    @Test
    void naoCriaSeJaExisteSuperAdminSenhaFracaOuLoginEmUso() {
        PerfilRepository perfis = mock(PerfilRepository.class);
        when(perfis.findByNome(SuperAdmin.PERFIL)).thenReturn(Optional.of(perfil(9L, SuperAdmin.PERFIL)));

        UsuarioRepository jaTem = mock(UsuarioRepository.class);
        when(jaTem.existsByPerfilNome(SuperAdmin.PERFIL)).thenReturn(true);
        bootstrap(jaTem, perfis, "suporte", "SenhaSuporte2026x").run(mock(ApplicationArguments.class));
        verify(jaTem, never()).save(any());

        UsuarioRepository fraca = mock(UsuarioRepository.class);
        bootstrap(fraca, perfis, "suporte", "curta1").run(mock(ApplicationArguments.class));
        verify(fraca, never()).save(any());

        UsuarioRepository emUso = mock(UsuarioRepository.class);
        when(emUso.existsByUsuario("suporte")).thenReturn(true);
        bootstrap(emUso, perfis, "suporte", "SenhaSuporte2026x").run(mock(ApplicationArguments.class));
        verify(emUso, never()).save(any());
    }
}
