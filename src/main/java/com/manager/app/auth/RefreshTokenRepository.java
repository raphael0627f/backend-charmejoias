package com.manager.app.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
    Optional<RefreshToken> findByToken(String token);

    // revoga todas as sessões renováveis do usuário (troca de senha)
    @Modifying
    @Query("update RefreshToken r set r.revoked = true where r.usuario = :usuario")
    void revogarTodosDoUsuario(com.manager.app.usuario.Usuario usuario);

    @Modifying
    @Query("delete from RefreshToken r where r.expiresAt < :agora or r.revoked = true")
    void deleteExpiradosOuRevogados(LocalDateTime agora);
}
