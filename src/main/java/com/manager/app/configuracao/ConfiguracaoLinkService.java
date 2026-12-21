package com.manager.app.configuracao;

import com.manager.app.configuracao.dto.ConfiguracaoLinkDTO;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.usuario.SuperAdmin;
import com.manager.app.usuario.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// links úteis cadastrados pela tela; o app.links do arquivo só serve de semente, importada uma única vez na primeira leitura
@Service
@RequiredArgsConstructor
public class ConfiguracaoLinkService {

    static final int MAX_LINKS = 50;
    static final int MAX_ROTULO = 80;
    static final int MAX_URL = 500;
    static final String CHAVE_HISTORICO = "links";

    private final JdbcTemplate jdbc;
    private final ConfiguracaoEmpresaProperties propriedades;
    private final UsuarioRepository usuarioRepository;

    /** Links ativos, na ordem, no contrato antigo da página /links. */
    @Transactional
    public List<ConfiguracaoEmpresaDTO.Link> visiveis() {
        importarSeNecessario();
        return jdbc.query("SELECT rotulo, url FROM configuracao_link WHERE ativo ORDER BY ordem, id",
                (rs, n) -> new ConfiguracaoEmpresaDTO.Link(rs.getString("rotulo"), rs.getString("url")));
    }

    @Transactional
    public List<ConfiguracaoLinkDTO.Item> listarTodos() {
        importarSeNecessario();
        return jdbc.query("""
                SELECT l.id, l.rotulo, l.url, l.ordem, l.ativo, l.atualizado_em,
                       COALESCE(NULLIF(u.primeiro_nome, ''), u.usuario) AS autor, p.nome AS perfil
                  FROM configuracao_link l
                  LEFT JOIN usuarios u ON u.id = l.atualizado_por_id
                  LEFT JOIN perfis p ON p.id = u.perfil_id
                 ORDER BY l.ordem, l.id
                """, (rs, n) -> new ConfiguracaoLinkDTO.Item(rs.getLong("id"), rs.getString("rotulo"), rs.getString("url"), rs.getInt("ordem"),
                rs.getBoolean("ativo"), rs.getTimestamp("atualizado_em").toLocalDateTime(),
                rs.getString("autor") == null || SuperAdmin.PERFIL.equals(rs.getString("perfil")) ? SuperAdmin.NOME_NEUTRO : rs.getString("autor")));
    }

    // a marca (uma linha) é inserida na mesma transação; só quem a inseriu importa, então duas leituras simultâneas não duplicam
    private void importarSeNecessario() {
        int marcou = jdbc.update("INSERT INTO configuracao_link_controle (id) VALUES (1) ON CONFLICT DO NOTHING");
        if (marcou == 0) return;
        Integer existentes = jdbc.queryForObject("SELECT count(*) FROM configuracao_link", Integer.class);
        if (existentes != null && existentes > 0) return;
        int ordem = 0;
        for (ConfiguracaoEmpresaProperties.Link l : propriedades.getLinks()) {
            if (l.getRotulo() == null || l.getRotulo().isBlank() || !urlValida(l.getUrl()) || l.getRotulo().trim().length() > MAX_ROTULO) continue;
            jdbc.update("INSERT INTO configuracao_link (rotulo, url, ordem) VALUES (?, ?, ?)", l.getRotulo().trim(), l.getUrl().trim(), ordem++);
        }
    }

    @Transactional
    public ConfiguracaoLinkDTO.Item criar(ConfiguracaoLinkDTO.Request r, String login) {
        importarSeNecessario();
        String rotulo = validarRotulo(r.rotulo());
        String url = validarUrl(r.url());
        Integer total = jdbc.queryForObject("SELECT count(*) FROM configuracao_link", Integer.class);
        if (total != null && total >= MAX_LINKS) throw new ItemInvalidoException("O limite é de " + MAX_LINKS + " links.");
        UUID usuarioId = usuario(login);
        boolean ativo = r.ativo() == null || r.ativo();
        Long id = jdbc.queryForObject("""
                INSERT INTO configuracao_link (rotulo, url, ordem, ativo, atualizado_por_id)
                VALUES (?, ?, COALESCE((SELECT max(ordem) + 1 FROM configuracao_link), 0), ?, ?) RETURNING id
                """, Long.class, rotulo, url, ativo, usuarioId);
        auditar("ALTERADO", null, descricao(rotulo, url, ativo), usuarioId);
        return buscar(id);
    }

    @Transactional
    public ConfiguracaoLinkDTO.Item atualizar(long id, ConfiguracaoLinkDTO.Request r, String login) {
        ConfiguracaoLinkDTO.Item atual = buscar(id);
        String rotulo = validarRotulo(r.rotulo());
        String url = validarUrl(r.url());
        boolean ativo = r.ativo() == null ? atual.ativo() : r.ativo();
        if (rotulo.equals(atual.rotulo()) && url.equals(atual.url()) && ativo == atual.ativo()) return atual;
        UUID usuarioId = usuario(login);
        jdbc.update("UPDATE configuracao_link SET rotulo = ?, url = ?, ativo = ?, atualizado_em = now(), atualizado_por_id = ? WHERE id = ?", rotulo, url, ativo, usuarioId, id);
        auditar("ALTERADO", descricao(atual.rotulo(), atual.url(), atual.ativo()), descricao(rotulo, url, ativo), usuarioId);
        return buscar(id);
    }

    @Transactional
    public void excluir(long id, String login) {
        ConfiguracaoLinkDTO.Item atual = buscar(id);
        jdbc.update("DELETE FROM configuracao_link WHERE id = ?", id);
        auditar("RESTAURADO", descricao(atual.rotulo(), atual.url(), atual.ativo()), null, usuario(login));
    }

    /** Reordena: a lista deve conter exatamente todos os ids existentes, na nova ordem. */
    @Transactional
    public List<ConfiguracaoLinkDTO.Item> ordenar(List<Long> ids, String login) {
        importarSeNecessario();
        List<Long> existentes = jdbc.queryForList("SELECT id FROM configuracao_link ORDER BY ordem, id", Long.class);
        if (ids == null || new HashSet<>(ids).size() != ids.size() || !new HashSet<>(ids).equals(new HashSet<>(existentes))) {
            throw new ItemInvalidoException("A nova ordem deve conter todos os links, sem repetição.");
        }
        if (!ids.equals(existentes)) {
            for (int i = 0; i < ids.size(); i++) jdbc.update("UPDATE configuracao_link SET ordem = ? WHERE id = ?", i, ids.get(i));
            auditar("ALTERADO", "ordem dos links alterada", "ordem dos links alterada", usuario(login));
        }
        return listarTodos();
    }

    private ConfiguracaoLinkDTO.Item buscar(long id) {
        return listarTodos().stream().filter(i -> i.id() == id).findFirst().orElseThrow(() -> new ObjetoNaoEncontradoException("Link não encontrado."));
    }

    private UUID usuario(String login) {
        return usuarioRepository.findByUsuario(login).map(u -> u.getId()).orElse(null);
    }

    private void auditar(String acao, String anterior, String novo, UUID usuarioId) {
        jdbc.update("INSERT INTO configuracao_empresa_auditoria (chave, acao, valor_anterior, valor_novo, alterado_por_id) VALUES (?, ?, ?, ?, ?)",
                CHAVE_HISTORICO, acao, anterior, novo, usuarioId);
    }

    private static String descricao(String rotulo, String url, boolean ativo) {
        return rotulo + " | " + url + (ativo ? "" : " (inativo)");
    }

    static String validarRotulo(String rotulo) {
        String r = rotulo == null ? "" : rotulo.trim();
        if (r.isEmpty()) throw new ItemInvalidoException("Informe o rótulo do link.");
        if (r.length() > MAX_ROTULO) throw new ItemInvalidoException("O rótulo deve ter no máximo " + MAX_ROTULO + " caracteres.");
        if (r.chars().anyMatch(Character::isISOControl)) throw new ItemInvalidoException("O rótulo contém caracteres inválidos.");
        return r;
    }

    static String validarUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) throw new ItemInvalidoException("Informe o endereço do link.");
        if (u.length() > MAX_URL) throw new ItemInvalidoException("O endereço deve ter no máximo " + MAX_URL + " caracteres.");
        if (!urlValida(u)) throw new ItemInvalidoException("O endereço do link deve ser uma URL completa começando com https://.");
        return u;
    }

    // somente https, com domínio, sem espaços/controle e sem usuário:senha embutido (bloqueia javascript:, data:, http: e demais esquemas)
    static boolean urlValida(String url) {
        if (url == null) return false;
        String u = url.trim();
        if (u.length() > MAX_URL || u.chars().anyMatch(c -> Character.isISOControl(c) || Character.isWhitespace(c))) return false;
        if (!u.toLowerCase(Locale.ROOT).startsWith("https://")) return false;
        try {
            URI uri = new URI(u);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isBlank() && uri.getUserInfo() == null;
        } catch (Exception e) {
            return false;
        }
    }
}
