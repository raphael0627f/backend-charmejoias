package com.manager.app.consignacao;

import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.TipoItem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ConsignacaoValidation {

    // consignação cancelada é só leitura e fica de fora dos demais módulos (acerto, pré-acerto, montagem, planejador);
    // a única exceção é usá-la como ORIGEM de itens ao copiar produtos para outro documento (feito no frontend, só leitura)
    public static void exigirNaoCancelada(com.manager.app.consignacao.Consignacao consignacao){
        if (consignacao != null && Boolean.TRUE.equals(consignacao.getCancelada())) {
            throw new ItemInvalidoException("Não é possível utilizar uma consignação cancelada.");
        }
    }

    public boolean clienteNovo(UUID clienteId){
        return clienteId == null;
    }

    public void validarItem(TipoItem tipo, UUID produtoId, Long produtoVariacaoId){
        if (produtoId == null) {
            throw new ItemInvalidoException("Informe o produto para consignações do tipo " + (tipo == null ? TipoItem.PRODUTO : tipo) + ".");
        }
    }

    public void validarClasse(TipoItem tipo, com.manager.app.produto.Produto produto){
        validarClasse(tipo, produto, "uma consignação");
    }

    public void validarClasse(TipoItem tipo, com.manager.app.produto.Produto produto, String documentoComArtigo){
        com.manager.app.produto.ClasseDoItem.validar(tipo, produto, documentoComArtigo);
    }

    // com a regra desligada (padrão da Charme) a API recusa qualquer item extra
    public static void exigirExtrasHabilitados(com.manager.app.configuracao.ConfiguracaoEmpresaProperties configuracao){
        if (configuracao == null || !configuracao.getRegras().isPermitirProdutosExtras()) {
            throw new ItemInvalidoException("Produtos extras não estão habilitados para esta empresa.");
        }
    }
}
