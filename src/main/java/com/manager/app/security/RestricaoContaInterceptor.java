package com.manager.app.security;

import com.manager.app.usuario.SuperAdmin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// contas restritas (etapa 2H, fatia C):
// - senha provisória (ADMIN com a senha inicial): só trocar a senha, consultar /auth/me, renovar o token e sair;
// - super administrador: só o painel de configuração (/configuracao-empresa/**) e as rotas de sessão. Não acessa nenhuma função do ERP,
//   nem as de leitura (que exigem só estar autenticado).
@Configuration
public class RestricaoContaInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    // marca sintética colocada na autenticação quando o token traz trocarSenha=true
    public static final String AUTORIDADE_SENHA_PROVISORIA = "SENHA_PROVISORIA";

    private static final java.util.Set<String> SESSAO = java.util.Set.of("/auth/me", "/auth/logout", "/auth/refresh", "/auth/trocar-senha", "/error");

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacao == null || !autenticacao.isAuthenticated()) return true;
        boolean superAdmin = false;
        boolean senhaProvisoria = false;
        for (GrantedAuthority a : autenticacao.getAuthorities()) {
            if (SuperAdmin.AUTORIDADE.equals(a.getAuthority())) superAdmin = true;
            if (AUTORIDADE_SENHA_PROVISORIA.equals(a.getAuthority())) senhaProvisoria = true;
        }
        String caminho = request.getRequestURI();
        if (SESSAO.contains(caminho)) return true;
        if (senhaProvisoria) {
            throw new AcessoNegadoException("Para continuar, é necessário trocar a senha inicial.",
                    "Senha provisória: rota " + caminho + " bloqueada até a troca de senha");
        }
        if (superAdmin && !caminho.equals("/configuracao-empresa") && !caminho.startsWith("/configuracao-empresa/")) {
            throw new AcessoNegadoException("Esta conta tem acesso apenas ao painel de configuração do sistema.",
                    "Super administrador: rota " + caminho + " fora do painel");
        }
        return true;
    }
}
