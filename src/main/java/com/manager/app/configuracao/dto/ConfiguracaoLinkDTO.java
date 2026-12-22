package com.manager.app.configuracao.dto;

import java.time.LocalDateTime;
import java.util.List;

public final class ConfiguracaoLinkDTO {

    private ConfiguracaoLinkDTO() {
    }

    public record Item(long id, String rotulo, String url, int ordem, boolean ativo, LocalDateTime atualizadoEm, String atualizadoPor) {
    }

    public record Request(String rotulo, String url, Boolean ativo) {
    }

    public record Ordem(List<Long> ids) {
    }
}
