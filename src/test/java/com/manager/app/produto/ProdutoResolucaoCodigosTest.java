package com.manager.app.produto;

import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProdutoResolucaoCodigosTest {

    ProdutoRepository repo = mock(ProdutoRepository.class);
    ProdutoResolucaoCodigos resolucao = new ProdutoResolucaoCodigos(repo);

    static Produto produto(String sku, String barras, String ref) {
        Produto p = new Produto();
        p.setId(UUID.randomUUID());
        p.setSku(sku);
        p.setCodigoBarras(barras);
        p.setReferencia(ref);
        p.setAtivo(true);
        p.setVariacoes(new ArrayList<>());
        return p;
    }

    @BeforeEach
    void setUp() {
        when(repo.buscarExataPorSkuOuCodigoBarrasEmLote(any(), any())).thenReturn(List.of());
        when(repo.buscarExataPorReferenciaEmLote(any(), any())).thenReturn(List.of());
    }

    @Test
    void duplicadosEspacosECaixaViramUmCodigoNaOrdemDaPrimeiraOcorrencia() {
        Produto p = produto("0001G", null, null);
        when(repo.buscarExataPorSkuOuCodigoBarrasEmLote(any(), any())).thenReturn(List.of(p));
        var r = resolucao.resolver(java.util.Arrays.asList(" 0001g ", "", "  ", "0001G", "XYZ", null), com.manager.app.produto.ClasseProduto.PRODUTO);
        assertEquals(2, r.size());
        assertEquals("0001g", r.get(0).codigo());
        assertEquals(List.of(p), r.get(0).produtos());
        assertTrue(r.get(1).produtos().isEmpty());
        @SuppressWarnings("unchecked") var cap = org.mockito.ArgumentCaptor.forClass(Collection.class);
        verify(repo).buscarExataPorSkuOuCodigoBarrasEmLote(cap.capture(), any());
        assertEquals(Set.of("0001G", "XYZ"), Set.copyOf(cap.getValue()));
    }

    @Test
    void duasConsultasNoTotalIndependenteDoTamanhoDaLista() {
        List<String> codigos = IntStream.range(0, 300).mapToObj(i -> "C" + i).toList();
        resolucao.resolver(codigos, com.manager.app.produto.ClasseProduto.PRODUTO);
        verify(repo, times(1)).buscarExataPorSkuOuCodigoBarrasEmLote(any(), any());
        verify(repo, times(1)).buscarExataPorReferenciaEmLote(any(), any());
        verify(repo, times(1)).buscarInativosEmLote(any(), any()); // 3 consultas fixas, não uma por código
        verifyNoMoreInteractions(repo);
    }

    @Test
    void variacaoAtivaPorSkuOuCodigoDeBarrasInformaAVariacao() {
        Produto p = produto("0002", null, null);
        ProdutoVariacao ativa = new ProdutoVariacao();
        ativa.setId(55L); ativa.setSku("0002-AU"); ativa.setCodigoBarras("789"); ativa.setAtivo(true);
        ProdutoVariacao inativa = new ProdutoVariacao();
        inativa.setId(56L); inativa.setSku("0002-XX"); inativa.setAtivo(false);
        p.getVariacoes().add(ativa);
        p.getVariacoes().add(inativa);
        when(repo.buscarExataPorSkuOuCodigoBarrasEmLote(any(), any())).thenReturn(List.of(p));
        var r = resolucao.resolver(List.of("0002-au", "789", "0002-xx", "0002"), com.manager.app.produto.ClasseProduto.PRODUTO);
        assertEquals(55L, r.get(0).variacaoId());
        assertEquals(55L, r.get(1).variacaoId());
        assertTrue(r.get(2).produtos().isEmpty()); // variação inativa não resolve
        assertNull(r.get(3).variacaoId()); // SKU do próprio produto
        assertEquals(1, r.get(3).produtos().size());
    }

    @Test
    void referenciaSoEConsultadaParaOsCodigosSemSkuNemCodigoDeBarras() {
        Produto porSku = produto("A1", null, null);
        Produto porRef = produto("B", null, "REF-9");
        when(repo.buscarExataPorSkuOuCodigoBarrasEmLote(any(), any())).thenReturn(List.of(porSku));
        when(repo.buscarExataPorReferenciaEmLote(any(), any())).thenReturn(List.of(porRef));
        var r = resolucao.resolver(List.of("a1", "ref-9"), com.manager.app.produto.ClasseProduto.PRODUTO);
        assertEquals(porSku, r.get(0).produtos().get(0));
        assertEquals(porRef, r.get(1).produtos().get(0));
        @SuppressWarnings("unchecked") var cap = org.mockito.ArgumentCaptor.forClass(Collection.class);
        verify(repo).buscarExataPorReferenciaEmLote(cap.capture(), any());
        assertEquals(Set.of("REF-9"), Set.copyOf(cap.getValue()));
    }

    @Test
    void referenciaRepetidaDevolveTodosOsCandidatos() {
        Produto a = produto("A", null, "R1");
        Produto b = produto("B", null, "R1");
        when(repo.buscarExataPorReferenciaEmLote(any(), any())).thenReturn(List.of(a, b));
        assertEquals(2, resolucao.resolver(List.of("r1"), com.manager.app.produto.ClasseProduto.PRODUTO).get(0).produtos().size());
    }

    @Test
    void codigoSoDeProdutoInativoEhInativoENaoAdicionavel() {
        Produto inativo = produto("OLD1", null, null);
        inativo.setAtivo(false);
        inativo.setNome("Anel antigo");
        when(repo.buscarInativosEmLote(any(), any())).thenReturn(List.of(inativo));
        var r = resolucao.resolver(List.of("old1", "NADA"), com.manager.app.produto.ClasseProduto.PRODUTO);
        assertTrue(r.get(0).produtos().isEmpty());
        assertEquals(inativo, r.get(0).inativo());
        assertNull(r.get(1).inativo());
        @SuppressWarnings("unchecked") var cap = org.mockito.ArgumentCaptor.forClass(Collection.class);
        verify(repo, times(1)).buscarInativosEmLote(cap.capture(), any());
        assertEquals(Set.of("OLD1", "NADA"), Set.copyOf(cap.getValue()));
    }

    @Test
    void variacaoInativaDeProdutoAtivoTambemEhInativo() {
        Produto p = produto("0003", null, null);
        ProdutoVariacao v = new ProdutoVariacao();
        v.setId(9L); v.setSku("0003-X"); v.setAtivo(false);
        p.getVariacoes().add(v);
        when(repo.buscarInativosEmLote(any(), any())).thenReturn(List.of(p));
        assertEquals(p, resolucao.resolver(List.of("0003-x"), com.manager.app.produto.ClasseProduto.PRODUTO).get(0).inativo());
    }

    @Test
    void semRestantesNaoConsultaInativos() {
        Produto p = produto("A1", null, null);
        when(repo.buscarExataPorSkuOuCodigoBarrasEmLote(any(), any())).thenReturn(List.of(p));
        resolucao.resolver(List.of("a1"), com.manager.app.produto.ClasseProduto.PRODUTO);
        verify(repo, never()).buscarInativosEmLote(any(), any());
    }

    @Test
    void limiteEListaVaziaTemMensagemFormal() {
        List<String> muitos = IntStream.range(0, 501).mapToObj(i -> "C" + i).toList();
        assertEquals("Informe no máximo 500 códigos por vez.", assertThrows(ItemInvalidoException.class, () -> resolucao.resolver(muitos, com.manager.app.produto.ClasseProduto.PRODUTO)).getMessage());
        assertThrows(ItemInvalidoException.class, () -> resolucao.resolver(List.of(), com.manager.app.produto.ClasseProduto.PRODUTO));
        assertThrows(ItemInvalidoException.class, () -> resolucao.resolver(List.of(" ", ""), com.manager.app.produto.ClasseProduto.PRODUTO));
        assertEquals(500, resolucao.resolver(IntStream.range(0, 500).mapToObj(i -> "C" + i).toList(), com.manager.app.produto.ClasseProduto.PRODUTO).size());
    }
}
