package com.manager.app.configuracao;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ConfiguracaoEmpresaService {

    static final String CAMINHO_LOGO = "/configuracao-empresa/logo";
    static final String CAMINHO_ICONE = "/configuracao-empresa/icone";
    static final String CAMINHO_FAVICON = "/configuracao-empresa/favicon";

    private final ConfiguracaoEmpresaProperties propriedades;
    private final ResourceLoader resourceLoader;

    public ConfiguracaoEmpresaProperties propriedades() {
        return propriedades;
    }

    public ConfiguracaoEmpresaDTO obter() {
        var e = propriedades.getEmpresa();
        var m = propriedades.getMarca();
        var mo = propriedades.getModulos();
        var r = propriedades.getRegras();
        return new ConfiguracaoEmpresaDTO(
                new ConfiguracaoEmpresaDTO.Empresa(e.getNome(), e.getNomeCurto(), e.getSegmento()),
                new ConfiguracaoEmpresaDTO.Marca(m.getCorPrimaria(), m.getTituloAba(), m.getDescricao(), CAMINHO_LOGO, CAMINHO_ICONE,
                        m.getCorPrimariaEscura(), vazioParaNulo(m.getCorSecundaria()), CAMINHO_FAVICON),
                new ConfiguracaoEmpresaDTO.Modulos(mo.isPedidos(), mo.isAgenda(), mo.isPlanejadorRota(), mo.isFluxoCaixa(), mo.isFinanceiro(), mo.isInfinitepay(),
                        mo.isNotaFiscal(), mo.isSpc(), mo.isMontagem(), mo.isMostruario(), mo.isIndicadores(), mo.isBackup(), mo.isJoias()),
                new ConfiguracaoEmpresaDTO.Regras(r.getNcmPadrao(), r.getUnidadePadrao(), r.isReferenciaObrigatoriaEmVariavel(), r.isDatasConsignacaoObrigatorias(),
                        r.isMostrarDataPreAcertoNaConsignacao(), r.isMostrarPreAcertoNoAcerto(), r.isImpressoMostraDataCriacao(), r.isEtiquetaImprimeReferencia(), r.isPermitirProdutosExtras()),
                propriedades.getImpressos().getConsignacao().stream().map(i -> new ConfiguracaoEmpresaDTO.ImpressoConsignacao(i.getTipo(), i.getRotulo())).toList(),
                new ConfiguracaoEmpresaDTO.Etiquetas(propriedades.getEtiquetas().getModeloPadrao(),
                        propriedades.getEtiquetas().getModelos().stream().map(x -> new ConfiguracaoEmpresaDTO.ModeloEtiqueta(x.getId(), x.getRotulo(), x.isUsaTamanho())).toList()));
    }

    // links úteis da página /links: URLs internas, por isso só para usuário autenticado
    public List<ConfiguracaoEmpresaDTO.Link> links() {
        return propriedades.getLinks().stream().map(l -> new ConfiguracaoEmpresaDTO.Link(l.getRotulo(), l.getUrl())).toList();
    }

    public record Imagem(byte[] conteudo, String tipo) {
    }

    public Optional<Imagem> logo() {
        return carregar(propriedades.getMarca().getLogo());
    }

    public Optional<Imagem> icone() {
        return carregar(propriedades.getMarca().getIcone());
    }

    // favicon próprio da empresa; sem ele, vale o ícone da marca
    public Optional<Imagem> favicon() {
        String favicon = propriedades.getMarca().getFavicon();
        return carregar(favicon == null || favicon.isBlank() ? propriedades.getMarca().getIcone() : favicon);
    }

    private static String vazioParaNulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    // logo dos relatórios (nulo = o relatório sai sem logo)
    public byte[] logoRelatorio() {
        return carregar(propriedades.getMarca().getLogoRelatorio()).map(Imagem::conteudo).orElse(null);
    }

    private Optional<Imagem> carregar(String local) {
        if (local == null || local.isBlank()) return Optional.empty();
        Resource recurso = resourceLoader.getResource(local.trim());
        if (!recurso.exists()) return Optional.empty();
        try (InputStream in = recurso.getInputStream()) {
            return Optional.of(new Imagem(in.readAllBytes(), tipoDe(local)));
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    static String tipoDe(String local) {
        String nome = local.toLowerCase(Locale.ROOT);
        if (nome.endsWith(".svg")) return "image/svg+xml";
        if (nome.endsWith(".jpg") || nome.endsWith(".jpeg")) return "image/jpeg";
        if (nome.endsWith(".gif")) return "image/gif";
        if (nome.endsWith(".ico")) return "image/x-icon";
        return "image/png";
    }
}
