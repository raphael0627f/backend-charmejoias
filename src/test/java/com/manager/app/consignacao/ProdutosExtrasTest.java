package com.manager.app.consignacao;

import com.manager.app.acertoconsignacao.AcertoConsignacao;
import com.manager.app.acertoconsignacao.AcertoConsignacaoProduto;
import com.manager.app.acertoconsignacao.AcertoConsignacaoRepository;
import com.manager.app.configuracao.ConfiguracaoEmpresaProperties;
import com.manager.app.configuracao.ConfiguracaoTestes;
import com.manager.app.consignacao.dto.ConsignacaoProdutoRequestDTO;
import com.manager.app.consignacao.dto.ConsignacaoRequestDTO;
import com.manager.app.montagem.MontagemMostruarioRepository;
import com.manager.app.mostruario.Mostruario;
import com.manager.app.mostruario.MostruarioService;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.TipoItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

// produtos extras (Etapa 2D): itens fora da lista normal, só aceitos com app.regras.permitir-produtos-extras
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ProdutosExtrasTest {

    @Mock ConsignacaoRepository repository;
    @Mock AcertoConsignacaoRepository acertoConsignacaoRepository;
    @Mock MontagemMostruarioRepository montagemMostruarioRepository;
    @Mock ConsignacaoProdutoRepository consignacaoProdutoRepository;
    @Mock MostruarioService mostruarioService;
    @Mock ProdutoService produtoService;
    @Mock UsuarioAuditorAware usuarioAuditorAware;
    @Mock com.manager.app.usuario.UsuarioResumoMapper usuarioResumoMapper;
    @Spy ConsignacaoValidation validation = new ConsignacaoValidation();
    @Spy ConfiguracaoEmpresaProperties configuracaoEmpresa = ConfiguracaoTestes.comPerfil("beijo");
    @InjectMocks ConsignacaoService service;

    private final UUID produtoId = UUID.randomUUID();
    private final UUID outroId = UUID.randomUUID();

    private ConsignacaoProdutoRequestDTO item(UUID produto, int quantidade, String preco) {
        ConsignacaoProdutoRequestDTO i = new ConsignacaoProdutoRequestDTO();
        i.setProdutoId(produto);
        i.setQuantidade(quantidade);
        i.setPreco(new BigDecimal(preco));
        return i;
    }

    private ConsignacaoRequestDTO requisicao(List<ConsignacaoProdutoRequestDTO> normais, List<ConsignacaoProdutoRequestDTO> extras) {
        ConsignacaoRequestDTO r = new ConsignacaoRequestDTO();
        r.setMostruarioId(1L);
        r.setTipo(TipoItem.PRODUTO);
        r.setProdutos(normais);
        r.setProdutosExtras(extras);
        return r;
    }

    private void prepararMocks() {
        for (UUID id : List.of(produtoId, outroId)) {
            Produto produto = new Produto();
            produto.setId(id);
            produto.setNome("Produto de teste");
            produto.setPrecoVenda(new BigDecimal("10.00"));
            when(produtoService.findByIdAndAtivo(id)).thenReturn(produto);
        }
        when(mostruarioService.findById(1L)).thenReturn(new Mostruario());
        when(repository.save(any(Consignacao.class))).thenAnswer(i -> i.getArgument(0));
        when(usuarioAuditorAware.getCurrentAuditor()).thenReturn(Optional.empty());
    }

    @Test
    void criaComExtrasMarcadosETotaisIncluemTodosOsItens() {
        prepararMocks();
        Consignacao c = service.create(requisicao(List.of(item(produtoId, 2, "10.00")), List.of(item(outroId, 3, "5.00"))));
        assertThat(c.getProdutos()).hasSize(2);
        assertThat(c.getProdutosNormais()).hasSize(1);
        assertThat(c.getProdutosExtras()).hasSize(1);
        assertThat(c.getProdutosExtras().get(0).isExtra()).isTrue();
        assertThat(c.getProdutosNormais().get(0).isExtra()).isFalse();
        assertThat(c.getQuantidadeTotal()).isEqualTo(5);
        assertThat(c.getValorTotal()).isEqualByComparingTo("35.00");
    }

    @Test
    void semExtrasNadaMudaEListaDeExtrasFicaVazia() {
        prepararMocks();
        configuracaoEmpresa.getRegras().setPermitirProdutosExtras(false);
        Consignacao c = service.create(requisicao(List.of(item(produtoId, 2, "10.00")), null));
        assertThat(c.getProdutosExtras()).isEmpty();
        assertThat(c.getValorTotal()).isEqualByComparingTo("20.00");
    }

    @Test
    void regraDesligadaRecusaExtrasComMensagemFormal() {
        prepararMocks();
        configuracaoEmpresa.getRegras().setPermitirProdutosExtras(false);
        ConsignacaoRequestDTO r = requisicao(List.of(item(produtoId, 2, "10.00")), List.of(item(outroId, 1, "5.00")));
        assertThatThrownBy(() -> service.create(r))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("Produtos extras não estão habilitados para esta empresa.");
    }

    @Test
    void listaDeExtrasVaziaComRegraDesligadaEhAceita() {
        prepararMocks();
        configuracaoEmpresa.getRegras().setPermitirProdutosExtras(false);
        Consignacao c = service.create(requisicao(List.of(item(produtoId, 1, "10.00")), List.of()));
        assertThat(c.getProdutos()).hasSize(1);
    }

    @Test
    void sincronizaExtrasSemTocarNosNormaisEViceVersa() {
        prepararMocks();
        Consignacao existente = service.create(requisicao(List.of(item(produtoId, 2, "10.00")), List.of(item(produtoId, 1, "10.00"), item(outroId, 3, "5.00"))));
        existente.setId(9L);
        long seq = 100;
        for (ConsignacaoProduto linha : existente.getProdutos()) linha.setId(seq++); // equals do item é por id (o banco gera)
        existente.setConfirmada(false);
        existente.setCancelada(false);
        when(repository.findById(9L)).thenReturn(Optional.of(existente));
        ConsignacaoProduto normal = existente.getProdutosNormais().get(0);

        // altera a quantidade do extra do mesmo produto, remove o outro extra e mantém o normal igual
        ConsignacaoRequestDTO r = requisicao(List.of(item(produtoId, 2, "10.00")), List.of(item(produtoId, 4, "10.00")));
        r.setId(9L);
        Consignacao atualizada = service.update(r);

        assertThat(atualizada.getProdutosNormais()).containsExactly(normal);
        assertThat(normal.getQuantidade()).isEqualTo(2);
        assertThat(atualizada.getProdutosExtras()).hasSize(1);
        assertThat(atualizada.getProdutosExtras().get(0).getQuantidade()).isEqualTo(4);

        // remove todos os extras: os normais continuam
        ConsignacaoRequestDTO semExtras = requisicao(List.of(item(produtoId, 2, "10.00")), null);
        semExtras.setId(9L);
        assertThat(service.update(semExtras).getProdutosExtras()).isEmpty();
        assertThat(existente.getProdutosNormais()).containsExactly(normal);

        // remove o normal, adiciona um extra: o extra novo nasce marcado
        ConsignacaoRequestDTO soExtra = requisicao(new ArrayList<>(), List.of(item(outroId, 1, "7.00")));
        soExtra.setId(9L);
        Consignacao c = service.update(soExtra);
        assertThat(c.getProdutosNormais()).isEmpty();
        assertThat(c.getProdutosExtras()).hasSize(1);
    }

    @Test
    void acertoDistingueNormalDeExtraDoMesmoProduto() {
        Produto produto = new Produto();
        produto.setId(produtoId);
        Consignacao c = new Consignacao();
        ConsignacaoProduto normal = new ConsignacaoProduto();
        normal.setProduto(produto);
        normal.setQuantidade(5);
        normal.setPreco(new BigDecimal("10.00"));
        ConsignacaoProduto extra = new ConsignacaoProduto();
        extra.setProduto(produto);
        extra.setQuantidade(2);
        extra.setPreco(new BigDecimal("10.00"));
        extra.setExtra(true);
        c.getProdutos().add(normal);
        c.getProdutos().add(extra);

        AcertoConsignacao acerto = new AcertoConsignacao();
        acerto.setConsignacao(c);
        AcertoConsignacaoProduto devolvidoExtra = new AcertoConsignacaoProduto();
        devolvidoExtra.setProduto(produto);
        devolvidoExtra.setQuantidade(1);
        devolvidoExtra.setExtra(true);
        acerto.getProdutos().add(devolvidoExtra);

        // devolveu 1 do extra: o normal segue inteiro (5) e o extra fica com 1 -> 6 acertados, R$ 60,00
        assertThat(acerto.getQuantidadeProdutosAcertados()).isEqualTo(6);
        assertThat(acerto.getValorTotalProdutosAcertados()).isEqualByComparingTo("60.00");
        assertThat(acerto.getQuantidadeProdutosDevolvidos()).isEqualTo(1);
    }

    @Test
    void impressoTrazExtrasNoFimNumGrupoProprioComMarca() {
        prepararMocks();
        Consignacao c = service.create(requisicao(List.of(item(produtoId, 2, "10.00")), List.of(item(outroId, 3, "5.00"))));
        c.setId(1L);
        List<java.util.Map<String, ?>> linhas = service.dataConsignacao(c);
        assertThat(linhas).hasSize(2);
        assertThat(linhas.get(0).get("extra")).isEqualTo(false);
        assertThat(linhas.get(1).get("extra")).isEqualTo(true);
        assertThat(linhas.get(1).get("tipoProduto")).isEqualTo("Extras");
        assertThat((String) linhas.get(1).get("nomeProduto")).endsWith("(Extra)");
        assertThat((String) linhas.get(0).get("nomeProduto")).doesNotContain("Extra");
    }

    // correção da montagem (retirar/somar): extras do mesmo produto não são tocados nem usados
    @Test
    void retirarEAdicionarProdutosIgnoramExtraDoMesmoProduto() {
        prepararMocks();
        Consignacao c = service.create(requisicao(List.of(item(produtoId, 2, "10.00")), List.of(item(produtoId, 5, "10.00"))));
        c.setId(7L);
        c.setConfirmada(false);
        c.setCancelada(false);
        long seq = 200;
        for (ConsignacaoProduto linha : c.getProdutos()) linha.setId(seq++);
        when(repository.findById(7L)).thenReturn(Optional.of(c));

        service.retirarProdutos(7L, List.of(new ConsignacaoItemAdicionar(produtoId, null, 2)));
        assertThat(c.getProdutosNormais()).isEmpty();
        assertThat(c.getProdutosExtras()).hasSize(1);
        assertThat(c.getProdutosExtras().get(0).getQuantidade()).isEqualTo(5);

        service.adicionarProdutos(7L, List.of(new ConsignacaoItemAdicionar(produtoId, null, 3)));
        assertThat(c.getProdutosNormais()).hasSize(1);
        assertThat(c.getProdutosNormais().get(0).getQuantidade()).isEqualTo(3);
        assertThat(c.getProdutosExtras().get(0).getQuantidade()).isEqualTo(5);
    }
}
