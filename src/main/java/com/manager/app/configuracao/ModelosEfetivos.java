package com.manager.app.configuracao;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

// monta as listas de etiquetas e impressos em vigor a partir das tabelas; null = tabela vazia (vale o arquivo, objeto inalterado)
final class ModelosEfetivos {

    private ModelosEfetivos() {
    }

    record LinhaEtiqueta(String id, boolean ativo, String rotulo, int ordem, boolean padrao) {
    }

    record LinhaImpresso(String tipo, boolean ativo, String rotulo, String relatorio, String relatorioSemCliente, int ordem) {
    }

    static List<LinhaEtiqueta> linhasEtiqueta(JdbcTemplate jdbc) {
        return jdbc.query("SELECT id, ativo, rotulo, ordem, padrao FROM configuracao_etiqueta_modelo ORDER BY ordem, id",
                (rs, n) -> new LinhaEtiqueta(rs.getString("id"), rs.getBoolean("ativo"), rs.getString("rotulo"), rs.getInt("ordem"), rs.getBoolean("padrao")));
    }

    static List<LinhaImpresso> linhasImpresso(JdbcTemplate jdbc) {
        return jdbc.query("SELECT tipo, ativo, rotulo, relatorio, relatorio_sem_cliente, ordem FROM configuracao_impresso ORDER BY ordem, tipo",
                (rs, n) -> new LinhaImpresso(rs.getString("tipo"), rs.getBoolean("ativo"), rs.getString("rotulo"), rs.getString("relatorio"),
                        rs.getString("relatorio_sem_cliente"), rs.getInt("ordem")));
    }

    static ConfiguracaoEmpresaProperties.Etiquetas etiquetas(JdbcTemplate jdbc, ConfiguracaoEmpresaProperties.Etiquetas arquivo) {
        List<LinhaEtiqueta> linhas = linhasEtiqueta(jdbc);
        if (linhas.isEmpty()) return null;
        var r = new ConfiguracaoEmpresaProperties.Etiquetas();
        r.setModeloLegadoTinta(arquivo.getModeloLegadoTinta());
        r.setModeloLegadoPadrao(arquivo.getModeloLegadoPadrao());
        List<ConfiguracaoEmpresaProperties.ModeloEtiqueta> modelos = new ArrayList<>();
        String padrao = null;
        for (LinhaEtiqueta l : linhas) {
            var catalogo = ModelosCatalogo.etiqueta(l.id());
            if (catalogo.isEmpty() || !l.ativo()) continue;
            var c = catalogo.get();
            var doArquivo = arquivo.getModelos().stream().filter(m -> m.getId().equalsIgnoreCase(c.id())).findFirst().orElse(null);
            var m = new ConfiguracaoEmpresaProperties.ModeloEtiqueta();
            m.setId(c.id());
            m.setRotulo(l.rotulo() != null && !l.rotulo().isBlank() ? l.rotulo() : doArquivo != null && doArquivo.getRotulo() != null ? doArquivo.getRotulo() : c.rotuloPadrao());
            m.setRelatorio(c.relatorio());
            m.setUsaTamanho(c.usaTamanho());
            m.setLogo(doArquivo != null ? doArquivo.getLogo() : c.logo());
            m.setRodape(doArquivo != null ? doArquivo.getRodape() : c.rodape());
            m.setInstagram(doArquivo != null ? doArquivo.getInstagram() : c.instagram());
            modelos.add(m);
            if (l.padrao()) padrao = c.id();
        }
        if (modelos.isEmpty()) return null;
        final String escolhido = padrao;
        r.setModeloPadrao(escolhido != null ? escolhido : modelos.stream().anyMatch(m -> m.getId().equalsIgnoreCase(arquivo.getModeloPadrao()))
                ? arquivo.getModeloPadrao() : modelos.get(0).getId());
        r.setModelos(modelos);
        return r;
    }

    static ConfiguracaoEmpresaProperties.Impressos impressos(JdbcTemplate jdbc, ConfiguracaoEmpresaProperties.Impressos arquivo) {
        List<LinhaImpresso> linhas = linhasImpresso(jdbc);
        if (linhas.isEmpty()) return null;
        var r = new ConfiguracaoEmpresaProperties.Impressos();
        List<ConfiguracaoEmpresaProperties.ImpressoConsignacao> lista = new ArrayList<>();
        for (LinhaImpresso l : linhas) {
            if (!l.ativo() || !ModelosCatalogo.tipoImpressoValido(l.tipo())) continue;
            var doArquivo = arquivo.getConsignacao().stream().filter(i -> i.getTipo() != null && i.getTipo().equalsIgnoreCase(l.tipo())).findFirst().orElse(null);
            var i = new ConfiguracaoEmpresaProperties.ImpressoConsignacao();
            i.setTipo(l.tipo());
            i.setRotulo(l.rotulo());
            i.setCabecalho(doArquivo != null ? doArquivo.getCabecalho() : null);
            i.setRodape(doArquivo != null ? doArquivo.getRodape() : null);
            i.setRelatorio(l.relatorio());
            i.setRelatorioSemCliente(l.relatorioSemCliente());
            lista.add(i);
        }
        if (lista.isEmpty()) return null;
        r.setConsignacao(lista);
        return r;
    }
}
