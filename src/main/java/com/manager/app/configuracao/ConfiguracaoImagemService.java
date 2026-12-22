package com.manager.app.configuracao;

import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.usuario.SuperAdmin;
import com.manager.app.usuario.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// imagens da marca enviadas pela tela, guardadas no banco; sem linha vale a imagem do arquivo/classpath (padrão da instalação)
@Service
@RequiredArgsConstructor
public class ConfiguracaoImagemService {

    private static final long TTL_MS = 20_000;

    private final JdbcTemplate jdbc;
    private final UsuarioRepository usuarioRepository;

    private record Entrada(Optional<Imagem> imagem, long carregadoEm) {
    }

    private final Map<String, Entrada> cache = new ConcurrentHashMap<>();

    /** conteúdo servido; o etag muda sempre que a imagem muda. */
    public record Imagem(byte[] conteudo, String tipo, String etag, int largura, int altura, int tamanho, LocalDateTime atualizadoEm, String atualizadoPor) {
    }

    /** imagem do banco, se houver (cache curto, invalidado ao trocar). */
    public Optional<Imagem> doBanco(ImagemMarca imagem) {
        return doBancoPorChave(imagem.chave());
    }

    /** imagem do banco por chave completa (também as de etiquetas e impressos). */
    public Optional<Imagem> doBancoPorChave(String chave) {
        Entrada e = cache.get(chave);
        if (e != null && System.currentTimeMillis() - e.carregadoEm() < TTL_MS) return e.imagem();
        List<Imagem> linhas = jdbc.query("""
                SELECT i.conteudo, i.tipo_mime, i.sha256, i.largura, i.altura, i.tamanho, i.atualizado_em,
                       COALESCE(NULLIF(u.primeiro_nome, ''), u.usuario) AS autor, p.nome AS perfil
                  FROM configuracao_imagem i
                  LEFT JOIN usuarios u ON u.id = i.atualizado_por_id
                  LEFT JOIN perfis p ON p.id = u.perfil_id
                 WHERE i.chave = ?
                """, (rs, n) -> new Imagem(rs.getBytes("conteudo"), rs.getString("tipo_mime"), rs.getString("sha256"), rs.getInt("largura"),
                rs.getInt("altura"), rs.getInt("tamanho"), rs.getTimestamp("atualizado_em").toLocalDateTime(),
                autorVisivel(rs.getString("autor"), rs.getString("perfil"))), chave);
        Optional<Imagem> resultado = linhas.stream().findFirst();
        cache.put(chave, new Entrada(resultado, System.currentTimeMillis()));
        return resultado;
    }

    // o super administrador nunca aparece como autor
    private static String autorVisivel(String autor, String perfil) {
        return autor == null || SuperAdmin.PERFIL.equals(perfil) ? SuperAdmin.NOME_NEUTRO : autor;
    }

    @Transactional
    public Imagem salvar(ImagemMarca imagem, byte[] conteudo, String login) {
        return salvarPorChave(imagem.chave(), imagem.grande(), conteudo, login);
    }

    @Transactional
    public void restaurar(ImagemMarca imagem, String login) {
        restaurarPorChave(imagem.chave(), login);
    }

    @Transactional
    public Imagem salvarPorChave(String chave, boolean grande, byte[] conteudo, String login) {
        ImagemValidador.Resultado r = ImagemValidador.validar(grande, conteudo);
        UUID usuarioId = usuarioRepository.findByUsuario(login).map(u -> u.getId()).orElse(null);
        String sha = sha256(conteudo);
        String anterior = descricaoAtual(chave);
        String novo = r.tipoMime() + ", " + conteudo.length + " bytes, " + r.largura() + "x" + r.altura() + ", sha256 " + sha.substring(0, 12);
        if (anterior != null && anterior.equals(novo)) {
            return doBancoPorChave(chave).orElseThrow();
        }
        jdbc.update("""
                INSERT INTO configuracao_imagem (chave, conteudo, tipo_mime, tamanho, sha256, largura, altura, atualizado_em, atualizado_por_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, now(), ?)
                ON CONFLICT (chave) DO UPDATE SET conteudo = EXCLUDED.conteudo, tipo_mime = EXCLUDED.tipo_mime, tamanho = EXCLUDED.tamanho,
                    sha256 = EXCLUDED.sha256, largura = EXCLUDED.largura, altura = EXCLUDED.altura, atualizado_em = now(),
                    atualizado_por_id = EXCLUDED.atualizado_por_id
                """, chave, conteudo, r.tipoMime(), conteudo.length, sha, r.largura(), r.altura(), usuarioId);
        jdbc.update("""
                INSERT INTO configuracao_empresa_auditoria (chave, acao, valor_anterior, valor_novo, alterado_por_id)
                VALUES (?, 'ALTERADO', ?, ?, ?)
                """, chave, anterior, novo, usuarioId);
        cache.remove(chave);
        return doBancoPorChave(chave).orElseThrow();
    }

    @Transactional
    public void restaurarPorChave(String chave, String login) {
        UUID usuarioId = usuarioRepository.findByUsuario(login).map(u -> u.getId()).orElse(null);
        String anterior = descricaoAtual(chave);
        if (jdbc.update("DELETE FROM configuracao_imagem WHERE chave = ?", chave) > 0) {
            jdbc.update("""
                    INSERT INTO configuracao_empresa_auditoria (chave, acao, valor_anterior, valor_novo, alterado_por_id)
                    VALUES (?, 'RESTAURADO', ?, NULL, ?)
                    """, chave, anterior, usuarioId);
        }
        cache.remove(chave);
    }

    private String descricaoAtual(String chave) {
        List<String> d = jdbc.query("SELECT tipo_mime, tamanho, largura, altura, sha256 FROM configuracao_imagem WHERE chave = ?",
                (rs, n) -> rs.getString(1) + ", " + rs.getInt(2) + " bytes, " + rs.getInt(3) + "x" + rs.getInt(4) + ", sha256 " + rs.getString(5).substring(0, 12),
                chave);
        return d.isEmpty() ? null : d.get(0);
    }

    public static String sha256(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new ItemInvalidoException("Não foi possível calcular a assinatura da imagem.");
        }
    }
}
