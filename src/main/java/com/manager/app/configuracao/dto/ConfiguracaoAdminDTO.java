package com.manager.app.configuracao.dto;

import java.time.LocalDateTime;
import java.util.List;

// contratos da API /configuracao-empresa/admin (etapa 2H, fatia B)
public final class ConfiguracaoAdminDTO {

    private ConfiguracaoAdminDTO() {
    }

    // origem: ARQUIVO (vale o padrão da instalação) ou BANCO (valor gravado pela tela)
    public record Item(String chave, String grupo, String rotulo, String tipo, String valor, String valorArquivo, String origem,
                       List<String> dependeDe) {
    }

    public record Alteracao(@jakarta.validation.constraints.NotBlank String chave, String valor) {
    }

    public record AlteracaoRequest(@jakarta.validation.Valid @jakarta.validation.constraints.NotEmpty List<Alteracao> alteracoes, boolean confirmar) {
    }

    public record Aviso(String chave, String modulo, String mensagem) {
    }

    // resposta do PUT/DELETE gravado: itens alterados já com o valor em vigor
    public record Resultado(List<Item> itens) {
    }

    // 409: nada foi gravado; reenviar com confirmar=true para aplicar
    public record ConfirmacaoNecessaria(String menssage, boolean confirmacaoNecessaria, List<Aviso> avisos) {
    }

    public record Historico(Long id, String chave, String rotulo, String grupo, String acao, String valorAnterior, String valorNovo,
                            LocalDateTime alteradoEm, String alteradoPor) {
    }
}
