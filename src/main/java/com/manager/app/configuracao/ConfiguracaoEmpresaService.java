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
    // imagens enviadas pela tela (banco); opcional para quem monta o serviço só com arquivo
    private ConfiguracaoImagemService imagensBanco;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setImagensBanco(ConfiguracaoImagemService imagensBanco) {
        this.imagensBanco = imagensBanco;
    }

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

    public record Imagem(byte[] conteudo, String tipo, String etag) {
        public Imagem(byte[] conteudo, String tipo) {
            this(conteudo, tipo, null);
        }
    }

    public Optional<Imagem> logo() {
        return imagem(ImagemMarca.LOGO);
    }

    public Optional<Imagem> icone() {
        return imagem(ImagemMarca.ICONE);
    }

    // favicon próprio da empresa; sem ele, vale o ícone da marca (o enviado pela tela, se houver)
    public Optional<Imagem> favicon() {
        return imagem(ImagemMarca.FAVICON);
    }

    // banco > arquivo/classpath
    public Optional<Imagem> imagem(ImagemMarca imagem) {
        if (imagensBanco != null) {
            var doBanco = imagensBanco.doBanco(imagem);
            if (doBanco.isPresent()) return doBanco.map(b -> new Imagem(b.conteudo(), b.tipo(), b.etag()));
        }
        var marca = propriedades.getMarca();
        return switch (imagem) {
            case LOGO -> carregar(marca.getLogo());
            case ICONE -> carregar(marca.getIcone());
            case LOGO_RELATORIO -> carregar(marca.getLogoRelatorio());
            case FAVICON -> {
                if (imagensBanco != null) {
                    var icone = imagensBanco.doBanco(ImagemMarca.ICONE);
                    if (icone.isPresent() && (marca.getFavicon() == null || marca.getFavicon().isBlank())) {
                        yield icone.map(b -> new Imagem(b.conteudo(), b.tipo(), b.etag()));
                    }
                }
                yield carregar(marca.getFavicon() == null || marca.getFavicon().isBlank() ? marca.getIcone() : marca.getFavicon());
            }
        };
    }

    private static String vazioParaNulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    // logo dos relatórios (nulo = o relatório sai sem logo)
    public byte[] logoRelatorio() {
        return imagem(ImagemMarca.LOGO_RELATORIO).map(Imagem::conteudo).orElse(null);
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
