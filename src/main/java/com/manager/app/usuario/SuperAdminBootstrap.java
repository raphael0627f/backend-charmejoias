package com.manager.app.usuario;

import com.manager.app.auth.SenhaPolitica;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

// cria o super administrador na subida, SÓ quando (1) ainda não existe nenhum usuário com o perfil SUPER_ADMIN e (2) as variáveis de ambiente
// APP_SUPERADMIN_USUARIO e APP_SUPERADMIN_SENHA estão definidas. Sem as variáveis não faz nada e não dá erro. A senha é guardada com hash (como as
// demais) e nunca é registrada em log. Idempotente: depois de criado, as variáveis podem ser removidas do ambiente.
@Slf4j
@Component
public class SuperAdminBootstrap implements ApplicationRunner {

    private final UsuarioRepository usuarioRepository;
    private final PerfilRepository perfilRepository;
    private final PasswordEncoder passwordEncoder;
    private final String login;
    private final String senha;

    public SuperAdminBootstrap(UsuarioRepository usuarioRepository, PerfilRepository perfilRepository, PasswordEncoder passwordEncoder,
                               @Value("${app.superadmin.usuario:}") String login, @Value("${app.superadmin.senha:}") String senha) {
        this.usuarioRepository = usuarioRepository;
        this.perfilRepository = perfilRepository;
        this.passwordEncoder = passwordEncoder;
        this.login = login == null ? "" : login.trim();
        this.senha = senha == null ? "" : senha;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (login.isEmpty() || senha.isEmpty()) return;
        if (usuarioRepository.existsByPerfilNome(SuperAdmin.PERFIL)) return;
        if (usuarioRepository.existsByUsuario(login)) {
            log.warn("O super administrador não foi criado: o nome de usuário informado já está em uso.");
            return;
        }
        if (!SenhaPolitica.atende(senha, login, SenhaPolitica.MINIMO_SUPER_ADMIN)) {
            log.warn("O super administrador não foi criado: a senha informada não atende à política mínima ({} caracteres, com letras e números).",
                    SenhaPolitica.MINIMO_SUPER_ADMIN);
            return;
        }
        Perfil perfil = perfilRepository.findByNome(SuperAdmin.PERFIL).orElse(null);
        if (perfil == null) {
            log.warn("O super administrador não foi criado: o perfil {} não existe (migration V102 pendente).", SuperAdmin.PERFIL);
            return;
        }
        Usuario usuario = new Usuario();
        usuario.setUsuario(login);
        usuario.setSenha(passwordEncoder.encode(senha));
        usuario.setPrimeiroNome("Suporte");
        usuario.setPerfil(perfil);
        usuario.setAtivo(true);
        usuarioRepository.save(usuario);
        log.info("Super administrador criado a partir das variáveis de ambiente.");
    }
}
