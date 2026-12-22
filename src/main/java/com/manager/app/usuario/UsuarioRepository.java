package com.manager.app.usuario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

public interface UsuarioRepository extends JpaRepository<Usuario, UUID>, JpaSpecificationExecutor<Usuario> {
    Optional<Usuario> findByUsuario(String usuario);
    boolean existsByUsuario(String usuario);
    boolean existsByUsuarioAndIdNot(String usuario, UUID id);
    boolean existsByPerfil(Perfil perfil);

    // unicidade de login ignorando maiúsculas e espaços nas pontas (só na criação/troca; a autenticação continua exata)
    @org.springframework.data.jpa.repository.Query("select count(u) > 0 from Usuario u where lower(trim(u.usuario)) = lower(trim(:login))")
    boolean existeLogin(@org.springframework.data.repository.query.Param("login") String login);

    @org.springframework.data.jpa.repository.Query("select count(u) > 0 from Usuario u where lower(trim(u.usuario)) = lower(trim(:login)) and u.id <> :id")
    boolean existeLoginEmOutro(@org.springframework.data.repository.query.Param("login") String login, @org.springframework.data.repository.query.Param("id") UUID id);
    boolean existsByPerfilNome(String nome);
    // outros super administradores ativos (proteção do último)
    long countByPerfilNomeAndAtivoTrueAndIdNot(String nome, UUID id);
}
