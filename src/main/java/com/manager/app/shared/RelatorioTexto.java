package com.manager.app.shared;

// auxiliar das expressões dos relatórios (.jasper): campo ausente ou em branco não vira o texto "null" e some junto com o separador
public final class RelatorioTexto {

    private RelatorioTexto() {
    }

    // texto do valor, ou vazio se ausente
    public static String vazio(Object valor) {
        return valor == null ? "" : valor.toString();
    }

    // junta as partes preenchidas com o separador; com todas preenchidas o resultado é o mesmo da concatenação direta
    public static String juntar(String separador, Object... partes) {
        StringBuilder sb = new StringBuilder();
        for (Object parte : partes) {
            if (parte == null || parte.toString().isBlank()) continue;
            if (sb.length() > 0) sb.append(separador);
            sb.append(parte);
        }
        return sb.toString();
    }
}
