package com.manager.app.security;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// mensagens do 403: formais e orientativas, em linguagem de tela. O nome interno da permissão NUNCA vai ao usuário (só ao log).
public final class MensagensAcesso {

    private MensagensAcesso() {}

    public static final String PADRAO = "Você não possui permissão para executar esta ação. Solicite ao administrador do sistema a liberação.";

    private static final Map<String, String> ROTULOS = new LinkedHashMap<>();

    static {
        ROTULOS.put("CONTA_PAGAR_VISUALIZAR", "consultar contas a pagar");
        ROTULOS.put("CONTA_PAGAR_GERENCIAR", "gerenciar contas a pagar");
        ROTULOS.put("CONTA_PAGAR_PAGAR", "registrar pagamentos de contas a pagar");
        ROTULOS.put("CONTA_PAGAR_ESTORNAR", "estornar pagamentos de contas a pagar");
        ROTULOS.put("CONTA_RECEBER_VISUALIZAR", "consultar contas a receber");
        ROTULOS.put("CONTA_RECEBER_GERENCIAR", "gerenciar contas a receber");
        ROTULOS.put("CONTA_RECEBER_RECEBER", "registrar recebimentos");
        ROTULOS.put("CONTA_RECEBER_ESTORNAR", "estornar recebimentos");
        ROTULOS.put("CREDITO_CLIENTE_VISUALIZAR", "consultar o crédito do cliente");
        ROTULOS.put("CREDITO_CLIENTE_GERENCIAR", "gerenciar o crédito do cliente");
        ROTULOS.put("CREDITO_CLIENTE_APLICAR", "aplicar o crédito do cliente");
        ROTULOS.put("CONTA_RECEBER_DESCONTO_TOTAL", "quitar contas a receber com desconto total");
        ROTULOS.put("CONTA_PAGAR_DESCONTO_TOTAL", "quitar contas a pagar com desconto total");
        ROTULOS.put("MOVIMENTACAO_VISUALIZAR", "consultar as movimentações de banco");
        ROTULOS.put("MOVIMENTACAO_GERENCIAR", "gerenciar as movimentações de banco");
        ROTULOS.put("CADASTRO_FINANCEIRO_GERENCIAR", "gerenciar os cadastros financeiros");
    }

    private static final Pattern NOME = Pattern.compile("'([A-Z][A-Z_]+)'");

    // "Para <acao> é necessária a permissão de <rótulo>. Solicite ao administrador do sistema a liberação." (acao em linguagem de tela, ex.: "devolver o excedente ao cliente")
    public static String exigindo(String acao, String permissao) {
        String rotulo = ROTULOS.get(permissao);
        if (rotulo == null) return PADRAO;
        return "Para " + acao + " é necessária a permissão de " + rotulo + ". Solicite ao administrador do sistema a liberação.";
    }

    // a partir da expressão do @PreAuthorize (hasAuthority('X') / hasAnyAuthority('A','B')): se todas as permissões são conhecidas, mensagem específica; senão a padrão
    public static String daExpressao(String expressao) {
        if (expressao == null) return PADRAO;
        Set<String> rotulos = new LinkedHashSet<>();
        Matcher m = NOME.matcher(expressao);
        while (m.find()) {
            String rotulo = ROTULOS.get(m.group(1));
            if (rotulo == null) return PADRAO;
            rotulos.add(rotulo);
        }
        if (rotulos.isEmpty()) return PADRAO;
        return "Para executar esta ação é necessária a permissão de " + String.join(" ou de ", rotulos) + ". Solicite ao administrador do sistema a liberação.";
    }
}
