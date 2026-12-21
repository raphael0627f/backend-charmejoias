package com.manager.app.usuario;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

// o super administrador (etapa 2H) é o suporte da instalação: só abre o painel de configuração do sistema e é invisível para os demais usuários
public final class SuperAdmin {

    public static final String PERFIL = "SUPER_ADMIN";
    // autoridade sintética colocada na autenticação quando o token é de super administrador (não existe em Permissao: nenhum perfil a recebe)
    public static final String AUTORIDADE = "SUPER_ADMIN";
    // texto neutro exibido no lugar do super administrador (autoria, histórico)
    public static final String NOME_NEUTRO = "Sistema";

    private SuperAdmin() {
    }

    public static boolean ehSuperAdmin(Perfil perfil) {
        return perfil != null && PERFIL.equals(perfil.getNome());
    }

    public static boolean ehSuperAdmin(Usuario usuario) {
        return usuario != null && ehSuperAdmin(usuario.getPerfil());
    }

    // quem está chamando a API é o super administrador?
    public static boolean chamadorEhSuperAdmin() {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacao == null) return false;
        for (GrantedAuthority a : autenticacao.getAuthorities()) {
            if (AUTORIDADE.equals(a.getAuthority())) return true;
        }
        return false;
    }
}
