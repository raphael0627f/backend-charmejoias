package com.manager.app.configuracao;

import com.manager.app.cliente.Cliente;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoProduto;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.consignacao.TipoRelatorioConsignacao;
import com.manager.app.endereco.Endereco;
import com.manager.app.etiqueta.EtiquetaService;
import com.manager.app.etiqueta.dto.EtiquetaProdutoDTO;
import com.manager.app.etiqueta.dto.EtiquetaRequestDTO;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.shared.TipoItem;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Ferramenta de regressão (fatia F): grava, normalizados, os PDFs sintéticos de TODOS os impressos e etiquetas da Charme e da Beijo.
// Só roda com -Dpdfdump.dir=<pasta>; o mesmo arquivo roda na main (sem o resolver) e na fatia F (resolver com tabelas vazias) e as pastas são comparadas.
class RegressaoPdfsDumpTest {

    static ConfiguracaoEmpresaProperties comoNaAplicacao(ConfiguracaoEmpresaProperties arquivo) throws Exception {
        try {
            Class<?> c = Class.forName("com.manager.app.configuracao.ConfiguracaoEmpresaResolver");
            JdbcTemplate jdbc = mock(JdbcTemplate.class); // consultas devolvem listas vazias = tabelas vazias
            ConfiguracaoEmpresaProperties r = (ConfiguracaoEmpresaProperties) c.getConstructor(JdbcTemplate.class).newInstance(jdbc);
            BeanUtils.copyProperties(arquivo, r);
            ((org.springframework.beans.factory.InitializingBean) r).afterPropertiesSet();
            return r;
        } catch (ClassNotFoundException e) {
            return arquivo;
        }
    }

    static String normalizar(byte[] pdf) {
        return new String(pdf, StandardCharsets.ISO_8859_1).replaceAll("/CreationDate ?\\([^)]*\\)", "").replaceAll("/ModDate ?\\([^)]*\\)", "").replaceAll("/ID ?\\[[^\\]]*\\]", "");
    }

    private static Consignacao consignacao(boolean comCliente) {
        Produto produto = new Produto();
        produto.setSku("SKU1");
        produto.setNome("Brinco de teste");
        ConsignacaoProduto item = new ConsignacaoProduto();
        item.setProduto(produto);
        item.setQuantidade(2);
        item.setPreco(new BigDecimal("10.00"));
        Consignacao c = new Consignacao();
        c.setProdutos(new ArrayList<>(List.of(item)));
        c.setDataEntrega(java.time.LocalDate.of(2026, 5, 4));
        if (comCliente) {
            Cliente cli = new Cliente();
            cli.setCodigo("C1");
            cli.setNome("Cliente de Teste");
            Endereco e = new Endereco();
            e.setMunicipio("Cidade de Teste");
            e.setLogradouro("Rua de Teste");
            e.setPrincipal(true);
            cli.setEnderecos(new ArrayList<>(List.of(e)));
            c.setCliente(cli);
        }
        return c;
    }

    private static void gravar(Path dir, String nome, java.util.concurrent.Callable<byte[]> gerar) throws Exception {
        String conteudo;
        try {
            conteudo = normalizar(gerar.call());
        } catch (Throwable t) {
            Throwable raiz = t;
            while (raiz.getCause() != null) raiz = raiz.getCause();
            conteudo = "ERRO: " + raiz.getClass().getSimpleName() + ": " + raiz.getMessage();
        }
        Files.writeString(dir.resolve(nome + ".txt"), conteudo, StandardCharsets.ISO_8859_1);
    }

    @Test
    void gravaTodosOsPdfs() throws Exception {
        String saida = System.getProperty("pdfdump.dir");
        Assumptions.assumeTrue(saida != null && !saida.isBlank());
        Path base = Path.of(saida);
        byte[] imagem = getClass().getResourceAsStream("/images/logo_charme.png").readAllBytes();
        for (String perfil : new String[]{"charme", "beijo"}) {
            ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.comPerfil(perfil.equals("beijo") ? new String[]{"beijo"} : new String[0]);
            ConfiguracaoEmpresaProperties config = comoNaAplicacao(arquivo);
            Path dir = Files.createDirectories(base.resolve(perfil));
            Path pasta = Files.createTempDirectory("impressos");
            for (var i : arquivo.getImpressos().getConsignacao()) {
                Files.write(pasta.resolve(i.getCabecalho()), imagem);
                Files.write(pasta.resolve(i.getRodape()), imagem);
            }
            for (boolean comCliente : new boolean[]{true, false}) {
                ConsignacaoService servico = mock(ConsignacaoService.class, CALLS_REAL_METHODS);
                ReflectionTestUtils.setField(servico, "configuracaoEmpresa", config);
                ReflectionTestUtils.setField(servico, "relatorioPath", pasta.toString());
                doReturn(consignacao(comCliente)).when(servico).findById(1L);
                for (TipoRelatorioConsignacao tipo : TipoRelatorioConsignacao.values()) {
                    gravar(dir, "impresso-" + tipo + (comCliente ? "-comCliente" : "-semCliente"), () -> servico.gerarRelatorio(1L, tipo));
                }
            }
            UUID produtoId = UUID.randomUUID();
            ProdutoService produtos = mock(ProdutoService.class);
            Produto p = new Produto();
            p.setId(produtoId);
            p.setNome("Produto de teste");
            p.setSku("SKU-001");
            p.setReferencia("REF-001");
            p.setPrecoVenda(new BigDecimal("59.90"));
            when(produtos.findById(produtoId)).thenReturn(p);
            EtiquetaService etiquetas = new EtiquetaService(produtos, config);
            for (var m : arquivo.getEtiquetas().getModelos()) {
                for (String tamanho : new String[]{null, "M"}) {
                    EtiquetaProdutoDTO item = new EtiquetaProdutoDTO();
                    item.setProdutoId(produtoId);
                    item.setQuantidade(4);
                    item.setTamanho(tamanho);
                    EtiquetaRequestDTO r = new EtiquetaRequestDTO();
                    r.setInicio(1);
                    r.setTipo(TipoItem.PRODUTO);
                    r.setModelo(m.getId());
                    r.setProdutos(List.of(item));
                    gravar(dir, "etiqueta-" + m.getId() + (tamanho == null ? "" : "-tam"), () -> etiquetas.gerarRelatorio(r));
                }
            }
        }
    }
}
