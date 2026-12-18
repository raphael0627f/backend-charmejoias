package com.manager.app.notafiscal;

import com.manager.app.notafiscal.cfop.CfopRepository;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.notafiscal.tabela.CfopReferencia;
import com.manager.app.configuracao.ConfiguracaoEmpresaProperties;
import com.manager.app.produto.ClasseProduto;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotaFiscalValidation {

    private final CfopRepository cfopRepository;
    private final ConfiguracaoEmpresaProperties configuracao;

    // a classe do item (PRODUTO ou JOIA; ausente = PRODUTO) precisa ser a do produto escolhido; sem o módulo
    // "joias" a nota só aceita produtos comuns e a classe JOIA responde 400
    public void validarClasseDoItem(ClasseProduto classeInformada, Produto produto){
        ClasseProduto esperada = ProdutoService.classeOuPadrao(classeInformada);
        ClasseProduto doProduto = ProdutoService.classeOuPadrao(produto.getClasse());
        if ((esperada == ClasseProduto.JOIA || doProduto == ClasseProduto.JOIA) && !configuracao.getModulos().isJoias()) {
            throw new ItemInvalidoException("A emissão de nota fiscal com joias não está habilitada para esta empresa.");
        }
        if (esperada != doProduto) {
            throw new ItemInvalidoException("O produto " + produto.getSku() + " é da classe " + doProduto
                    + " e não pode ser usado em uma nota fiscal com itens da classe " + esperada + ".");
        }
    }

    public void validarCfop(String cfop, String ufEmpresa, String ufCliente){
        CfopReferencia.Escopo escopo = CfopReferencia.escopoPara(ufEmpresa, ufCliente);
        boolean compativel = cfop != null
                && cfop.startsWith(escopo.getPrefixoCfop())
                && cfopRepository.existsById(cfop);
        if (!compativel) {
            throw new ItemInvalidoException("CFOP " + cfop + " incompatível com a operação (" + escopo + ") entre a UF da empresa (" + ufEmpresa + ") e a UF do cliente (" + ufCliente + ").");
        }
    }
}
