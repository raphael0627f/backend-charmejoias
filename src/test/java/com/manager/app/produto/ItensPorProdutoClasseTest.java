package com.manager.app.produto;

import com.manager.app.consignacao.ConsignacaoValidation;
import com.manager.app.indicadorconsignacao.IndicadorConsignacaoRepository;
import com.manager.app.pedido.PedidoValidation;
import com.manager.app.shared.TipoItem;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Etapa 2E, fatia C: o tipo do documento decide a classe esperada dos produtos dos itens
class ItensPorProdutoClasseTest {

    private final ConsignacaoValidation consignacao = new ConsignacaoValidation();
    private final PedidoValidation pedido = new PedidoValidation();

    private static Produto produto(String sku, ClasseProduto classe) {
        Produto p = new Produto();
        p.setSku(sku);
        p.setClasse(classe);
        return p;
    }

    @Test
    void classeQueCasaComOTipoEhAceita() {
        assertThatCode(() -> consignacao.validarClasse(TipoItem.JOIA, produto("0001J", ClasseProduto.JOIA))).doesNotThrowAnyException();
        assertThatCode(() -> consignacao.validarClasse(TipoItem.PRODUTO, produto("0002", ClasseProduto.PRODUTO))).doesNotThrowAnyException();
        assertThatCode(() -> pedido.validarClasse(TipoItem.JOIA, produto("0001J", ClasseProduto.JOIA))).doesNotThrowAnyException();
        // produto sem classe (legado em memória) vale como PRODUTO
        assertThatCode(() -> consignacao.validarClasse(TipoItem.PRODUTO, produto("0003", null))).doesNotThrowAnyException();
    }

    @Test
    void mensagemLiteralDaClasseIncompativelEmCadaDocumento() {
        assertThatThrownBy(() -> consignacao.validarClasse(TipoItem.PRODUTO, produto("0001J", ClasseProduto.JOIA)))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("O produto 0001J é da classe JOIA e não pode ser usado em uma consignação do tipo PRODUTO.");
        assertThatThrownBy(() -> consignacao.validarClasse(TipoItem.JOIA, produto("0002", ClasseProduto.PRODUTO), "um pré-acerto"))
                .hasMessage("O produto 0002 é da classe PRODUTO e não pode ser usado em um pré-acerto do tipo JOIA.");
        assertThatThrownBy(() -> consignacao.validarClasse(TipoItem.JOIA, produto("0002", ClasseProduto.PRODUTO), "um acerto"))
                .hasMessage("O produto 0002 é da classe PRODUTO e não pode ser usado em um acerto do tipo JOIA.");
        assertThatThrownBy(() -> pedido.validarClasse(TipoItem.JOIA, produto("0002", ClasseProduto.PRODUTO)))
                .hasMessage("O produto 0002 é da classe PRODUTO e não pode ser usado em um pedido do tipo JOIA.");
    }

    @Test
    void itemSempreExigeProdutoEPedidoPodeSerAvulsoSoNoTipoProduto() {
        assertThatThrownBy(() -> consignacao.validarItem(TipoItem.JOIA, null, null))
                .hasMessage("Informe o produto para consignações do tipo JOIA.");
        assertThatThrownBy(() -> consignacao.validarItem(TipoItem.PRODUTO, null, null))
                .hasMessage("Informe o produto para consignações do tipo PRODUTO.");
        assertThatCode(() -> consignacao.validarItem(TipoItem.JOIA, UUID.randomUUID(), 5L)).doesNotThrowAnyException();
        assertThatThrownBy(() -> pedido.validarItem(TipoItem.JOIA, null, null))
                .hasMessage("Informe o produto para pedidos do tipo JOIA.");
        assertThatCode(() -> pedido.validarItem(TipoItem.PRODUTO, null, null)).doesNotThrowAnyException(); // item avulso
        assertThatThrownBy(() -> pedido.validarItem(TipoItem.PRODUTO, null, 5L))
                .hasMessage("Informe o produto para informar a variação do produto.");
    }

    @Test
    void sqlDosIndicadoresNaoReferenciaMaisJoias() throws Exception {
        for (String campo : new String[]{"DEVOLVIDO", "QTD_VENDIDA", "VALOR_VENDIDO"}) {
            var f = IndicadorConsignacaoRepository.class.getDeclaredField(campo);
            f.setAccessible(true);
            String sql = (String) f.get(null);
            assertThat(sql.toLowerCase()).doesNotContain("joia").doesNotContain("dj.");
        }
    }

    @Test
    void resumosDeListagemExpoemOTipoDaConsignacao() throws Exception {
        assertThat(com.manager.app.consignacao.dto.ConsignacaoResumoDTO.class.getDeclaredField("tipo").getType()).isEqualTo(TipoItem.class);
        assertThat(com.manager.app.acertoconsignacao.dto.AcertoConsignacaoResumoDTO.class.getDeclaredField("tipo").getType()).isEqualTo(TipoItem.class);
        assertThat(com.manager.app.preacerto.dto.PreAcertoConsignacaoResumoDTO.class.getDeclaredField("tipo").getType()).isEqualTo(TipoItem.class);
    }
}
