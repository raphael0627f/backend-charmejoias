package com.manager.app.etiqueta;

import com.manager.app.etiqueta.dto.EtiquetaDTO;
import com.manager.app.etiqueta.dto.EtiquetaProdutoDTO;
import com.manager.app.etiqueta.dto.EtiquetaRequestDTO;
import com.manager.app.joia.Joia;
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
import com.manager.app.joia.JoiaService;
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
    private final JoiaService joiaService;
    private final com.manager.app.configuracao.ConfiguracaoEmpresaProperties configuracaoEmpresa;

    private List<EtiquetaDTO> dataEtiqueta(EtiquetaRequestDTO request, boolean usaTamanho){
        List<EtiquetaDTO> etiquetas = new ArrayList<>();
        EtiquetaDTO etiquetaVazia = new EtiquetaDTO(null, null, null, null, null);

        if(request.getInicio() > 1){
            for (int i = 1; i < request.getInicio(); i++) {
                etiquetas.add(etiquetaVazia);
            }
        }

        boolean isJoia = request.getTipo() == TipoItem.JOIA;

        for(EtiquetaProdutoDTO produtoEtiqueta : request.getProdutos()){
            EtiquetaDTO etiqueta = new EtiquetaDTO();

            if (isJoia) {
                Joia joia = joiaService.findById(produtoEtiqueta.getProdutoId());
                etiqueta.setDescricao(joia.getNome());
                etiqueta.setCodigoBarras(joia.getCodigo());
                etiqueta.setPrecoVenda(joia.getPrecoVenda());
            } else if (produtoEtiqueta.getProdutoVariacaoId() != null) {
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

    private void imagem(Map<String, Object> params, String parametro, String arquivo) {
        if (arquivo == null || arquivo.isBlank()) return;
        InputStream stream = getClass().getResourceAsStream("/images/" + arquivo);
        if (stream == null) throw new IllegalStateException("Imagem da etiqueta não encontrada: " + arquivo);
        params.put(parametro, stream);
    }

    public byte[] gerarRelatorio(EtiquetaRequestDTO request){
        var modelo = resolverModelo(request);
        try {
            JRBeanCollectionDataSource dataSource = new JRBeanCollectionDataSource(dataEtiqueta(request, modelo.isUsaTamanho()));
            Map<String, Object> params = new HashMap<>();
            imagem(params, "LOGO", modelo.getLogo());
            imagem(params, "RODAPE", modelo.getRodape());
            imagem(params, "INSTAGRAM", modelo.getInstagram());

            InputStream jasperStream = getClass().getResourceAsStream("/reports/etiqueta/" + modelo.getRelatorio());
            JasperPrint print = JasperFillManager.fillReport(jasperStream, params, dataSource);
            return JasperExportManager.exportReportToPdf(print);
        } catch (Exception e) {
            throw new RuntimeException("Erro ao gerar relatório de etiquetas", e);
        }
    }
}
