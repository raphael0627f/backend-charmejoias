package com.manager.app.produto;

import com.manager.app.configuracao.ConfiguracaoEmpresaProperties;
import com.manager.app.configuracao.ConfiguracaoTestes;
import com.manager.app.categoria.CategoriaService;
import com.manager.app.fornecedor.FornecedorService;
import com.manager.app.grupo.GrupoRepository;
import com.manager.app.grupo.GrupoValidation;
import com.manager.app.ncm.NcmService;
import com.manager.app.produto.dto.ProdutoRelacoesDTO;
import com.manager.app.produto.dto.ProdutoVariacaoRequestDTO;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoExistenteException;
import com.manager.app.variacao.ItemVariacao;
import com.manager.app.variacao.ItemVariacaoRepository;
import com.manager.app.variacao.Variacao;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Etapa 2E, fatia B: classe do produto (PRODUTO | JOIA) - unicidade por classe, filtro, permissão, módulo desligado
class ProdutoClasseTest {

    private final ProdutoRepository repository = mock(ProdutoRepository.class);
    private final ProdutoVariacaoRepository variacaoRepository = mock(ProdutoVariacaoRepository.class);
    private final ItemVariacaoRepository itemRepository = mock(ItemVariacaoRepository.class);
    private final GrupoRepository grupoRepository = mock(GrupoRepository.class);
    private final CategoriaService categoriaService = mock(CategoriaService.class);
    private final ProdutoValidation validation = new ProdutoValidation(repository, variacaoRepository);

    private ProdutoService servico(ConfiguracaoEmpresaProperties configuracao) {
        return new ProdutoService(repository, variacaoRepository, itemRepository, grupoRepository,
                mock(FornecedorService.class), categoriaService, mock(NcmService.class), validation,
                mock(GrupoValidation.class), mock(ProdutoImagemStorageService.class), configuracao);
    }

    private ProdutoService comJoias() {
        return servico(ConfiguracaoTestes.comPerfil("beijo"));
    }

    private ProdutoService semJoias() {
        return servico(ConfiguracaoTestes.padrao());
    }

    private static void autenticarCom(String... permissoes) {
        var autoridades = java.util.Arrays.stream(permissoes).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("u", "x", autoridades));
    }

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    private static Produto simples(String sku, ClasseProduto classe) {
        Produto p = new Produto();
        p.setSku(sku);
        p.setNome("Sintético");
        p.setTipo(TipoProduto.SIMPLES);
        p.setPrecoVenda(BigDecimal.TEN);
        p.setClasse(classe);
        return p;
    }

    private static ProdutoRelacoesDTO relacoes() {
        return new ProdutoRelacoesDTO(1L, null, new ArrayList<>(), null);
    }

    @Test
    void classeAusenteVaiParaProdutoEGravaComProdutoGerenciar() {
        autenticarCom("PRODUTO_GERENCIAR");
        when(repository.save(any(Produto.class))).thenAnswer(i -> i.getArgument(0));
        Produto criado = semJoias().create(simples("A1", null), relacoes(), null);
        assertThat(criado.getClasse()).isEqualTo(ClasseProduto.PRODUTO);
        verify(repository).existsBySkuAndClasse("A1", ClasseProduto.PRODUTO);
    }

    @Test
    void skuRepetidoEntreClassesEhAceitoEDentroDaClasseEhRecusado() {
        autenticarCom("PRODUTO_GERENCIAR", "JOIA_GERENCIAR");
        when(repository.save(any(Produto.class))).thenAnswer(i -> i.getArgument(0));
        // o SKU existe só como PRODUTO
        when(repository.existsBySkuAndClasse("X1", ClasseProduto.PRODUTO)).thenReturn(true);

        Produto joia = comJoias().create(simples("X1", ClasseProduto.JOIA), relacoes(), null);
        assertThat(joia.getClasse()).isEqualTo(ClasseProduto.JOIA);

        assertThatThrownBy(() -> comJoias().create(simples("X1", ClasseProduto.PRODUTO), relacoes(), null))
                .isInstanceOf(ObjetoExistenteException.class);
    }

    @Test
    void skuEmVariacaoDaMesmaClasseTambemBloqueiaOutraClasseNao() {
        when(variacaoRepository.existsBySkuAndClasse("V1-A", ClasseProduto.PRODUTO)).thenReturn(true);
        var servico = comJoias();
        assertThat(servico.skuDisponivel("V1-A", null, null, null)).isFalse();
        assertThat(servico.skuDisponivel("V1-A", ClasseProduto.PRODUTO, null, null)).isFalse();
        assertThat(servico.skuDisponivel("V1-A", ClasseProduto.JOIA, null, null)).isTrue();
    }

    @Test
    void proximoSkuConsideraApenasOsSkusDaClasse() {
        when(repository.findAllSkusByClasse(ClasseProduto.JOIA)).thenReturn(List.of("0001G"));
        when(variacaoRepository.findAllSkusByClasse(ClasseProduto.JOIA)).thenReturn(List.of());
        when(repository.findAllSkusByClasse(ClasseProduto.PRODUTO)).thenReturn(List.of("0001G", "0002G"));
        when(variacaoRepository.findAllSkusByClasse(ClasseProduto.PRODUTO)).thenReturn(List.of());
        var servico = comJoias();
        assertThat(servico.proximoSku("g", ClasseProduto.JOIA)).isEqualTo("0002G");
        assertThat(servico.proximoSku("g", null)).isEqualTo("0003G");
    }

    @Test
    @SuppressWarnings("unchecked")
    void listagemFiltraPorClasseEAusenteEhProduto() {
        when(repository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        comJoias().findAll(null, null, null, null, null, null, null, PageRequest.of(0, 10));
        comJoias().findAll(null, null, null, null, null, null, ClasseProduto.JOIA, PageRequest.of(0, 10));
        verify(repository, org.mockito.Mockito.times(2)).findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Pageable.class));
    }

    @Test
    void buscaExataUsaAClasseInformadaEPadraoProduto() {
        when(repository.buscarExataPorSkuOuCodigoBarras("T1", ClasseProduto.JOIA)).thenReturn(List.of(simples("T1", ClasseProduto.JOIA)));
        when(repository.buscarExataPorSkuOuCodigoBarras("T1", ClasseProduto.PRODUTO)).thenReturn(List.of(simples("T1", ClasseProduto.PRODUTO)));
        var servico = comJoias();
        assertThat(servico.buscarExata("T1", ClasseProduto.JOIA)).extracting(Produto::getClasse).containsExactly(ClasseProduto.JOIA);
        assertThat(servico.buscarExata("T1", null)).extracting(Produto::getClasse).containsExactly(ClasseProduto.PRODUTO);
    }

    @Test
    void moduloDesligadoRecusaJoiaEmTodasAsOperacoesEMantemProduto() {
        var servico = semJoias();
        String mensagem = "O cadastro de joias não está habilitado para esta empresa.";
        assertThatThrownBy(() -> servico.findAll(null, null, null, null, null, null, ClasseProduto.JOIA, PageRequest.of(0, 5)))
                .isInstanceOf(ItemInvalidoException.class).hasMessage(mensagem);
        assertThatThrownBy(() -> servico.proximoSku("A", ClasseProduto.JOIA)).hasMessage(mensagem);
        assertThatThrownBy(() -> servico.skuDisponivel("A", ClasseProduto.JOIA, null, null)).hasMessage(mensagem);
        assertThatThrownBy(() -> servico.buscarExata("A", ClasseProduto.JOIA)).hasMessage(mensagem);
        autenticarCom("JOIA_GERENCIAR", "PRODUTO_GERENCIAR");
        assertThatThrownBy(() -> servico.create(simples("J1", ClasseProduto.JOIA), relacoes(), null)).hasMessage(mensagem);
        verify(repository, never()).save(any());
        assertThat(servico.skuDisponivel("A", null, null, null)).isTrue();
    }

    @Test
    void permissaoDependeDaClasse() {
        when(repository.save(any(Produto.class))).thenAnswer(i -> i.getArgument(0));
        var servico = comJoias();

        autenticarCom("PRODUTO_GERENCIAR");
        assertThatThrownBy(() -> servico.create(simples("J1", ClasseProduto.JOIA), relacoes(), null))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(servico.create(simples("P1", ClasseProduto.PRODUTO), relacoes(), null).getClasse()).isEqualTo(ClasseProduto.PRODUTO);

        autenticarCom("JOIA_GERENCIAR");
        assertThat(servico.create(simples("J2", ClasseProduto.JOIA), relacoes(), null).getClasse()).isEqualTo(ClasseProduto.JOIA);
        assertThatThrownBy(() -> servico.create(simples("P2", ClasseProduto.PRODUTO), relacoes(), null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> servico.create(simples("P3", null), relacoes(), null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void inativarEReativarExigemAPermissaoDaClasse() {
        UUID id = UUID.randomUUID();
        Produto joia = simples("J9", ClasseProduto.JOIA);
        joia.setId(id);
        joia.setAtivo(true);
        when(repository.findById(id)).thenReturn(Optional.of(joia));
        var servico = comJoias();
        autenticarCom("PRODUTO_GERENCIAR");
        assertThatThrownBy(() -> servico.deactivate(id)).isInstanceOf(AccessDeniedException.class);
        assertThat(joia.isAtivo()).isTrue();
        autenticarCom("JOIA_GERENCIAR");
        servico.deactivate(id);
        assertThat(joia.isAtivo()).isFalse();
        servico.activate(id);
        assertThat(joia.isAtivo()).isTrue();
    }

    @Test
    void trocarAClasseDeProdutoExistenteEBloqueado() {
        UUID id = UUID.randomUUID();
        Produto existente = simples("E1", ClasseProduto.JOIA);
        existente.setId(id);
        when(repository.findById(id)).thenReturn(Optional.of(existente));
        autenticarCom("JOIA_GERENCIAR", "PRODUTO_GERENCIAR");
        Produto pedido = simples("E1", ClasseProduto.PRODUTO);
        pedido.setId(id);
        assertThatThrownBy(() -> comJoias().update(pedido, relacoes(), null))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("Não é permitido alterar a classe de um produto já cadastrado.");
        assertThat(existente.getClasse()).isEqualTo(ClasseProduto.JOIA);
    }

    @Test
    void edicaoSemClasseMantemAClasseAtual() {
        UUID id = UUID.randomUUID();
        Produto existente = simples("E2", ClasseProduto.JOIA);
        existente.setId(id);
        when(repository.findById(id)).thenReturn(Optional.of(existente));
        autenticarCom("JOIA_GERENCIAR");
        Produto pedido = simples("E2", null);
        pedido.setId(id);
        pedido.setNome("Novo nome");
        Produto atualizado = comJoias().update(pedido, relacoes(), null);
        assertThat(atualizado.getClasse()).isEqualTo(ClasseProduto.JOIA);
        assertThat(atualizado.getNome()).isEqualTo("Novo nome");
        verify(repository).existsBySkuAndClasseAndIdNot("E2", ClasseProduto.JOIA, id);
    }

    @Test
    void variacaoRecebeAClasseDoPaiEOsCodigosDeBarrasSaoPorClasse() {
        autenticarCom("JOIA_GERENCIAR");
        when(repository.save(any(Produto.class))).thenAnswer(i -> i.getArgument(0));
        Variacao tamanho = new Variacao();
        tamanho.setId(7L);
        ItemVariacao item = new ItemVariacao();
        item.setId(70L);
        item.setVariacao(tamanho);
        when(itemRepository.findAllById(any())).thenReturn(List.of(item));

        Produto pai = simples("VJ1", ClasseProduto.JOIA);
        pai.setTipo(TipoProduto.VARIAVEL);
        pai.setPrecoVenda(null);
        ProdutoVariacaoRequestDTO req = new ProdutoVariacaoRequestDTO();
        req.setSku("VJ1-A");
        req.setPrecoVenda(BigDecimal.TEN);
        req.setQuantidadeEstoque(1);
        req.setItensVariacaoIds(List.of(70L));

        Produto criado = comJoias().create(pai, relacoes(), List.of(req));
        assertThat(criado.getVariacoes()).hasSize(1);
        assertThat(criado.getVariacoes().get(0).getClasse()).isEqualTo(ClasseProduto.JOIA);
        verify(variacaoRepository).existsBySkuAndClasse("VJ1-A", ClasseProduto.JOIA);
        verify(variacaoRepository).existsByCodigoBarrasAndClasse(anyString(), org.mockito.ArgumentMatchers.eq(ClasseProduto.JOIA));
        verify(variacaoRepository, never()).existsBySkuAndClasse(anyString(), org.mockito.ArgumentMatchers.eq(ClasseProduto.PRODUTO));
    }
}
