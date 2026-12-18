package com.manager.app.consignacao;

import com.manager.app.acertoconsignacao.AcertoConsignacaoRepository;
import com.manager.app.consignacao.dto.ConsignacaoProdutoRequestDTO;
import com.manager.app.consignacao.dto.ConsignacaoRequestDTO;
import com.manager.app.consignacao.dto.ConsignacaoResumoDTO;
import com.manager.app.montagem.MontagemMostruarioRepository;
import com.manager.app.mostruario.Mostruario;
import com.manager.app.mostruario.MostruarioService;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.security.UsuarioAuditorAware;
import com.manager.app.shared.TipoItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

// o backend sempre aceitou a consignação sem as datas de entrega, de pré-acerto e de acerto (a obrigatoriedade, quando
// app.regras.datas-consignacao-obrigatorias=true, é aplicada pelo formulário); com a regra desligada nada pode quebrar
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConsignacaoSemDatasTest {

    @Mock ConsignacaoRepository repository;
    @Mock AcertoConsignacaoRepository acertoConsignacaoRepository;
    @Mock MontagemMostruarioRepository montagemMostruarioRepository;
    @Mock ConsignacaoProdutoRepository consignacaoProdutoRepository;
    @Mock MostruarioService mostruarioService;
    @Mock ProdutoService produtoService;
    @Mock UsuarioAuditorAware usuarioAuditorAware;
    @Mock com.manager.app.usuario.UsuarioResumoMapper usuarioResumoMapper;
    @Spy ConsignacaoValidation validation = new ConsignacaoValidation();
    @InjectMocks ConsignacaoService service;

    private final UUID produtoId = UUID.randomUUID();

    private ConsignacaoRequestDTO requisicao(LocalDate entrega, LocalDate preAcerto, LocalDate acerto) {
        ConsignacaoProdutoRequestDTO item = new ConsignacaoProdutoRequestDTO();
        item.setProdutoId(produtoId);
        item.setQuantidade(2);
        item.setPreco(new BigDecimal("10.00"));
        ConsignacaoRequestDTO r = new ConsignacaoRequestDTO();
        r.setMostruarioId(1L);
        r.setTipo(TipoItem.PRODUTO);
        r.setProdutos(List.of(item));
        r.setDataEntrega(entrega);
        r.setDataPreAcertoConsignacao(preAcerto);
        r.setDataAcertoConsignacao(acerto);
        return r;
    }

    private void prepararMocks() {
        Produto produto = new Produto();
        produto.setId(produtoId);
        when(produtoService.findByIdAndAtivo(produtoId)).thenReturn(produto);
        when(mostruarioService.findById(1L)).thenReturn(new Mostruario());
        when(repository.save(any(Consignacao.class))).thenAnswer(i -> i.getArgument(0));
        when(usuarioAuditorAware.getCurrentAuditor()).thenReturn(Optional.empty());
    }

    @Test
    void criaSemNenhumaDataEMantemTudoNulo() {
        prepararMocks();
        Consignacao c = service.create(requisicao(null, null, null));
        assertThat(c.getDataEntrega()).isNull();
        assertThat(c.getDataPreAcertoConsignacao()).isNull();
        assertThat(c.getDataAcertoConsignacao()).isNull();
        assertThat(c.getProdutos()).hasSize(1);
    }

    @Test
    void criaComApenasUmaDasDatas() {
        prepararMocks();
        Consignacao c = service.create(requisicao(LocalDate.of(2026, 5, 4), null, null));
        assertThat(c.getDataEntrega()).isEqualTo(LocalDate.of(2026, 5, 4));
        assertThat(c.getDataPreAcertoConsignacao()).isNull();
    }

    @Test
    void atualizaRemovendoAsDatasQueExistiam() {
        prepararMocks();
        Consignacao existente = service.create(requisicao(LocalDate.of(2026, 5, 4), LocalDate.of(2026, 5, 20), LocalDate.of(2026, 6, 1)));
        existente.setId(9L);
        existente.setConfirmada(false);
        existente.setCancelada(false);
        when(repository.findById(9L)).thenReturn(Optional.of(existente));
        ConsignacaoRequestDTO r = requisicao(null, null, null);
        r.setId(9L);
        Consignacao atualizada = service.update(r);
        assertThat(atualizada.getDataEntrega()).isNull();
        assertThat(atualizada.getDataPreAcertoConsignacao()).isNull();
        assertThat(atualizada.getDataAcertoConsignacao()).isNull();
    }

    @Test
    void listagemResumidaComConsignacaoSemDatas() {
        Consignacao c = new Consignacao();
        c.setId(5L);
        c.setConfirmada(false);
        c.setCancelada(false);
        Page<Consignacao> pagina = new PageImpl<>(List.of(c));
        when(repository.findAll(ArgumentMatchers.<Specification<Consignacao>>any(), any(org.springframework.data.domain.Pageable.class))).thenReturn(pagina);
        Page<ConsignacaoResumoDTO> resultado = service.findAllResumo(null, null, null, null, null, null, null, null, null, null, null, null, null, PageRequest.of(0, 20));
        assertThat(resultado.getContent()).hasSize(1);
        ConsignacaoResumoDTO dto = resultado.getContent().get(0);
        assertThat(dto.getDataEntrega()).isNull();
        assertThat(dto.getDataPreAcertoConsignacao()).isNull();
        assertThat(dto.getDataAcertoConsignacao()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void filtroTipoNaListagemAplicaIgualdadeNoTipo() {
        when(repository.findAll(ArgumentMatchers.<Specification<Consignacao>>any(), any(org.springframework.data.domain.Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        service.findAllResumo(null, null, null, null, null, null, null, null, null, null, null, null, null, null, TipoItem.JOIA, PageRequest.of(0, 20));
        org.mockito.ArgumentCaptor<Specification<Consignacao>> captor = org.mockito.ArgumentCaptor.forClass(Specification.class);
        org.mockito.Mockito.verify(repository).findAll(captor.capture(), any(org.springframework.data.domain.Pageable.class));

        jakarta.persistence.criteria.Root<Consignacao> root = org.mockito.Mockito.mock(jakarta.persistence.criteria.Root.class);
        jakarta.persistence.criteria.CriteriaQuery<?> query = org.mockito.Mockito.mock(jakarta.persistence.criteria.CriteriaQuery.class);
        jakarta.persistence.criteria.CriteriaBuilder cb = org.mockito.Mockito.mock(jakarta.persistence.criteria.CriteriaBuilder.class);
        jakarta.persistence.criteria.Path<Object> caminho = org.mockito.Mockito.mock(jakarta.persistence.criteria.Path.class);
        when(root.get("tipo")).thenReturn(caminho);
        captor.getValue().toPredicate(root, query, cb);
        org.mockito.Mockito.verify(cb).equal(caminho, TipoItem.JOIA);
    }
}
