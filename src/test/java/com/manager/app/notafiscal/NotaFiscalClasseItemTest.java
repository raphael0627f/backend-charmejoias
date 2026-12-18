package com.manager.app.notafiscal;

import com.manager.app.configuracao.ConfiguracaoTestes;
import com.manager.app.notafiscal.cfop.CfopRepository;
import com.manager.app.produto.ClasseProduto;
import com.manager.app.produto.Produto;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Etapa 2E, fatia D: a nota fiscal aceita itens de classe PRODUTO ou JOIA; JOIA só com o módulo "joias" ligado.
// Nenhuma emissão: só a validação do item.
class NotaFiscalClasseItemTest {

    private final NotaFiscalValidation semModulo = new NotaFiscalValidation(Mockito.mock(CfopRepository.class), ConfiguracaoTestes.padrao());
    private final NotaFiscalValidation comModulo = new NotaFiscalValidation(Mockito.mock(CfopRepository.class), ConfiguracaoTestes.comPerfil("beijo"));

    private static Produto produto(String sku, ClasseProduto classe) {
        Produto p = new Produto();
        p.setSku(sku);
        p.setClasse(classe);
        return p;
    }

    @Test
    void semModuloNotaSoAceitaProdutoComumEClasseAusenteVaiPraProduto() {
        assertThatCode(() -> semModulo.validarClasseDoItem(null, produto("0001", ClasseProduto.PRODUTO))).doesNotThrowAnyException();
        assertThatCode(() -> semModulo.validarClasseDoItem(ClasseProduto.PRODUTO, produto("0001", null))).doesNotThrowAnyException();
    }

    @Test
    void semModuloClasseJoiaResponde400Formal() {
        assertThatThrownBy(() -> semModulo.validarClasseDoItem(ClasseProduto.JOIA, produto("0001J", ClasseProduto.JOIA)))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A emissão de nota fiscal com joias não está habilitada para esta empresa.");
        assertThatThrownBy(() -> semModulo.validarClasseDoItem(null, produto("0001J", ClasseProduto.JOIA)))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A emissão de nota fiscal com joias não está habilitada para esta empresa.");
    }

    @Test
    void comModuloAceitaAClasseEscolhidaEMensagemLiteralNaIncompatibilidade() {
        assertThatCode(() -> comModulo.validarClasseDoItem(ClasseProduto.JOIA, produto("0001J", ClasseProduto.JOIA))).doesNotThrowAnyException();
        assertThatCode(() -> comModulo.validarClasseDoItem(ClasseProduto.PRODUTO, produto("0002", ClasseProduto.PRODUTO))).doesNotThrowAnyException();
        assertThatThrownBy(() -> comModulo.validarClasseDoItem(ClasseProduto.PRODUTO, produto("0001J", ClasseProduto.JOIA)))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("O produto 0001J é da classe JOIA e não pode ser usado em uma nota fiscal com itens da classe PRODUTO.");
        assertThatThrownBy(() -> comModulo.validarClasseDoItem(ClasseProduto.JOIA, produto("0002", ClasseProduto.PRODUTO)))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("O produto 0002 é da classe PRODUTO e não pode ser usado em uma nota fiscal com itens da classe JOIA.");
    }
}
