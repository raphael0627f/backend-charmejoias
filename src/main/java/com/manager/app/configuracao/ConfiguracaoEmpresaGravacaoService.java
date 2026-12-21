package com.manager.app.configuracao;

import com.manager.app.shared.exception.ItemInvalidoException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.UUID;

// grava e restaura valores de configuracao_empresa com histórico (quem, quando, chave, anterior, novo) e invalida o snapshot do
// resolver depois do commit. Os endpoints, permissões e regras de negócio (contraste, avisos de dependência) entram na fatia B.
@Service
@RequiredArgsConstructor
public class ConfiguracaoEmpresaGravacaoService {

    private final JdbcTemplate jdbc;
    private final ConfiguracaoEmpresaResolver resolver;

    // grava os valores informados; os que já estão em vigor com o mesmo valor não geram registro
    @Transactional
    public void gravar(Map<ChaveConfiguracao, String> valores, UUID usuarioId) {
        for (var entrada : valores.entrySet()) {
            ChaveConfiguracao chave = entrada.getKey();
            String valor = entrada.getValue() == null ? null : entrada.getValue().trim();
            if (!chave.valido(valor)) {
                throw new ItemInvalidoException("O valor informado para \"" + chave.rotulo() + "\" não é válido.");
            }
            String anterior = resolver.valorEfetivo(chave);
            if (valor.equals(anterior)) continue;
            jdbc.update("""
                    INSERT INTO configuracao_empresa (chave, valor, tipo, atualizado_em, atualizado_por_id)
                    VALUES (?, ?, ?, now(), ?)
                    ON CONFLICT (chave) DO UPDATE SET valor = EXCLUDED.valor, tipo = EXCLUDED.tipo,
                        atualizado_em = now(), atualizado_por_id = EXCLUDED.atualizado_por_id
                    """, chave.chave(), valor, chave.tipo().name(), usuarioId);
            jdbc.update("""
                    INSERT INTO configuracao_empresa_auditoria (chave, acao, valor_anterior, valor_novo, alterado_por_id)
                    VALUES (?, 'ALTERADO', ?, ?, ?)
                    """, chave.chave(), anterior, valor, usuarioId);
        }
        invalidarAposCommit();
    }

    // apaga o valor do banco: a chave volta a valer o do arquivo
    @Transactional
    public void restaurar(ChaveConfiguracao chave, UUID usuarioId) {
        String anterior = resolver.valorEfetivo(chave);
        int removidas = jdbc.update("DELETE FROM configuracao_empresa WHERE chave = ?", chave.chave());
        if (removidas > 0) {
            jdbc.update("""
                    INSERT INTO configuracao_empresa_auditoria (chave, acao, valor_anterior, valor_novo, alterado_por_id)
                    VALUES (?, 'RESTAURADO', ?, NULL, ?)
                    """, chave.chave(), anterior, usuarioId);
        }
        invalidarAposCommit();
    }

    private void invalidarAposCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    resolver.invalidar();
                }
            });
        } else {
            resolver.invalidar();
        }
    }
}
