package com.manager.app.etiqueta;

import com.manager.app.etiqueta.dto.EtiquetaDTO;
import com.manager.app.etiqueta.dto.EtiquetaProdutoDTO;
import com.manager.app.etiqueta.dto.EtiquetaRequestDTO;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoVariacao;
import com.manager.app.shared.TipoItem;
import com.manager.app.configuracao.ConfiguracaoEmpresaProperties;
import com.manager.app.shared.exception.ItemInvalidoException;
import lombok.RequiredArgsConstructor;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.springframework.stereotype.Service;
import com.manager.app.produto.ProdutoService;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class EtiquetaService {

    private final ProdutoService produtoService;
    private final com.manager.app.configuracao.ConfiguracaoEmpresaProperties configuracaoEmpresa;

    // imagens enviadas pela tela (banco); opcional: sem ele valem só os arquivos do projeto
    private com.manager.app.configuracao.ConfiguracaoImagemService imagensBanco;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setImagensBanco(com.manager.app.configuracao.ConfiguracaoImagemService imagensBanco) {
        this.imagensBanco = imagensBanco;
    }

    private List<EtiquetaDTO> dataEtiqueta(EtiquetaRequestDTO request, boolean usaTamanho){
        List<EtiquetaDTO> etiquetas = new ArrayList<>();
        EtiquetaDTO etiquetaVazia = new EtiquetaDTO(null, null, null, null, null);

        if (request.getInicio() == null || request.getInicio() < 1) {
            throw new com.manager.app.shared.exception.ItemInvalidoException("Informe a posição inicial das etiquetas (a partir de 1).");
        }

        if(request.getInicio() > 1){
            for (int i = 1; i < request.getInicio(); i++) {
                etiquetas.add(etiquetaVazia);
            }
        }

        if (request.getProdutos() == null) {
            throw new com.manager.app.shared.exception.ItemInvalidoException("Informe os produtos das etiquetas.");
        }

        for(EtiquetaProdutoDTO produtoEtiqueta : request.getProdutos()){
            if (produtoEtiqueta.getProdutoId() == null && produtoEtiqueta.getProdutoVariacaoId() == null) {
                throw new com.manager.app.shared.exception.ItemInvalidoException("Informe o produto de cada etiqueta.");
            }
            if (produtoEtiqueta.getQuantidade() == null) {
                throw new com.manager.app.shared.exception.ItemInvalidoException("Informe a quantidade de cada etiqueta.");
            }
            EtiquetaDTO etiqueta = new EtiquetaDTO();

            if (produtoEtiqueta.getProdutoVariacaoId() != null) {
                ProdutoVariacao variacao = produtoService.findVariacaoById(produtoEtiqueta.getProdutoVariacaoId());
                etiqueta.setDescricao(variacao.getProduto().getNome());
                etiqueta.setCodigoBarras(variacao.getCodigoBarras());
                etiqueta.setPrecoVenda(variacao.getPrecoVenda());
                etiqueta.setSku(variacao.getSku());
            } else {
                Produto produto = produtoService.findById(produtoEtiqueta.getProdutoId());
                etiqueta.setDescricao(produto.getNome());
                etiqueta.setCodigoBarras(produto.getSku());
                etiqueta.setPrecoVenda(produto.getPrecoVenda());
                etiqueta.setSku(configuracaoEmpresa.getRegras().isEtiquetaImprimeReferencia() ? produto.getReferencia() : produto.getSku());
            }

            if (usaTamanho && produtoEtiqueta.getTamanho() != null && !produtoEtiqueta.getTamanho().isBlank()) {
                etiqueta.setTamanho(produtoEtiqueta.getTamanho().trim().toUpperCase(Locale.ROOT));
            }

            for (int i = 0; i < produtoEtiqueta.getQuantidade(); i++) {
                etiquetas.add(etiqueta);
            }
        }

        return etiquetas;
    }

    // modelo pedido (campo "modelo") ou, na falta, o equivalente do campo legado "impressora"; desconhecido = 400
    private ConfiguracaoEmpresaProperties.ModeloEtiqueta resolverModelo(EtiquetaRequestDTO request) {
        var etiquetas = configuracaoEmpresa.getEtiquetas();
        String id = request.getModelo();
        if (id == null || id.isBlank()) {
            id = request.getImpressora() == null ? etiquetas.getModeloPadrao()
                    : request.getImpressora() == Impressora.TINTA ? etiquetas.getModeloLegadoTinta() : etiquetas.getModeloLegadoPadrao();
        }
        final String procurado = id == null ? "" : id.trim();
        return etiquetas.getModelos().stream().filter(m -> m.getId().equalsIgnoreCase(procurado)).findFirst()
                .orElseThrow(() -> new ItemInvalidoException("Modelo de etiqueta não configurado: " + procurado + "."));
    }

    // banco (imagens.etiqueta.<ID>.<parametro>) > arquivo do projeto
    private void imagem(Map<String, Object> params, String parametro, String arquivo, String modeloId) {
        if (imagensBanco != null && modeloId != null) {
            var doBanco = imagensBanco.doBancoPorChave("imagens.etiqueta." + modeloId.toUpperCase(Locale.ROOT) + "." + parametro.toLowerCase(Locale.ROOT));
            if (doBanco.isPresent()) {
                params.put(parametro, new java.io.ByteArrayInputStream(doBanco.get().conteudo()));
                return;
            }
        }
        if (arquivo == null || arquivo.isBlank()) return;
        InputStream stream = getClass().getResourceAsStream("/images/" + arquivo);
        if (stream == null) throw new IllegalStateException("Imagem da etiqueta não encontrada: " + arquivo);
        params.put(parametro, stream);
    }

    public byte[] gerarRelatorio(EtiquetaRequestDTO request){
        var modelo = resolverModelo(request);
        return renderizar(modelo, dataEtiqueta(request, modelo.isUsaTamanho()));
    }

    private byte[] renderizar(ConfiguracaoEmpresaProperties.ModeloEtiqueta modelo, List<EtiquetaDTO> etiquetas) {
        try {
            JRBeanCollectionDataSource dataSource = new JRBeanCollectionDataSource(etiquetas);
            Map<String, Object> params = new HashMap<>();
            imagem(params, "LOGO", modelo.getLogo(), modelo.getId());
            imagem(params, "RODAPE", modelo.getRodape(), modelo.getId());
            imagem(params, "INSTAGRAM", modelo.getInstagram(), modelo.getId());

            InputStream jasperStream = getClass().getResourceAsStream("/reports/etiqueta/" + modelo.getRelatorio());
            JasperPrint print = JasperFillManager.fillReport(jasperStream, params, dataSource);
            return JasperExportManager.exportReportToPdf(print);
        } catch (Exception e) {
            throw new RuntimeException("Erro ao gerar relatório de etiquetas", e);
        }
    }

    /**
     * Prévia de um modelo do catálogo com DADOS FICTÍCIOS (nunca dados reais), pelo mesmo caminho de geração da impressão.
     * Vale para qualquer modelo do catálogo, ativo ou não; rótulo e imagens seguem o que está em vigor.
     */
    public byte[] gerarPrevia(com.manager.app.configuracao.ModelosCatalogo.Etiqueta catalogo) {
        var ativo = configuracaoEmpresa.getEtiquetas().getModelos().stream().filter(m -> m.getId().equalsIgnoreCase(catalogo.id())).findFirst().orElse(null);
        var modelo = new ConfiguracaoEmpresaProperties.ModeloEtiqueta();
        modelo.setId(catalogo.id());
        modelo.setRotulo(ativo != null ? ativo.getRotulo() : catalogo.rotuloPadrao());
        modelo.setRelatorio(catalogo.relatorio());
        modelo.setUsaTamanho(catalogo.usaTamanho());
        modelo.setLogo(ativo != null ? ativo.getLogo() : catalogo.logo());
        modelo.setRodape(ativo != null ? ativo.getRodape() : catalogo.rodape());
        modelo.setInstagram(ativo != null ? ativo.getInstagram() : catalogo.instagram());
        String[] tamanhos = {"P", "M", "G"};
        List<EtiquetaDTO> etiquetas = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            EtiquetaDTO e = new EtiquetaDTO();
            e.setDescricao("Produto de exemplo " + i);
            e.setCodigoBarras("789000000000" + i);
            e.setPrecoVenda(new java.math.BigDecimal("49.90").add(new java.math.BigDecimal(i)));
            e.setSku("EX-00" + i);
            if (catalogo.usaTamanho()) e.setTamanho(tamanhos[i % 3]);
            etiquetas.add(e);
        }
        return renderizar(modelo, etiquetas);
    }
}
