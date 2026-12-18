package com.manager.app.montagem;

import com.manager.app.cliente.Cliente;
import com.manager.app.endereco.Endereco;
import com.manager.app.mostruario.Mostruario;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class MontagemRelatorioServiceTest {

    private final MontagemMostruarioRepository repository = mock(MontagemMostruarioRepository.class);
    private final com.manager.app.agenda.AgendaMarcadorRepository agenda = mock(com.manager.app.agenda.AgendaMarcadorRepository.class);
    private final MontagemRelatorioService service = new MontagemRelatorioService(repository, agenda, new com.manager.app.configuracao.ConfiguracaoEmpresaService(com.manager.app.configuracao.ConfiguracaoTestes.padrao(), new org.springframework.core.io.DefaultResourceLoader()));
    private static final LocalDate ACERTO = LocalDate.of(2026, 12, 20);

    private static MontagemMostruario montagem(long id, StatusMontagem status, int instrucoes) {
        Cliente c = new Cliente();
        c.setCodigo("C" + id);
        c.setNome("Cliente " + id);
        Endereco e = new Endereco();
        e.setMunicipio("Cidade " + id);
        e.setPrincipal(true);
        c.setEnderecos(new ArrayList<>(List.of(e)));
        Mostruario m = new Mostruario();
        m.setDescricao("Mostruario " + id);
        MontagemMostruario mm = new MontagemMostruario();
        mm.setId(id);
        mm.setCliente(c);
        mm.setMostruario(m);
        mm.setStatus(status);
        for (int i = 1; i <= instrucoes; i++) {
            MontagemInstrucao ins = new MontagemInstrucao();
            ins.setOrdem(i);
            ins.setTexto("INSTRUCAO " + id + "-" + i);
            ins.setConcluida(i % 2 == 0);
            mm.getInstrucoes().add(ins);
        }
        return mm;
    }

    private static String texto(byte[] pdf) throws Exception {
        PdfReader leitor = new PdfReader(pdf);
        PdfTextExtractor extrator = new PdfTextExtractor(leitor);
        StringBuilder sb = new StringBuilder();
        for (int p = 1; p <= leitor.getNumberOfPages(); p++) sb.append(extrator.getTextFromPage(p)).append("\n");
        return sb.toString();
    }

    private static String pagina(byte[] pdf, int numero) throws Exception {
        return new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(numero);
    }

    private static int paginas(byte[] pdf) throws Exception {
        return new PdfReader(pdf).getNumberOfPages();
    }

    @Test
    void geraUmPdfComAsMontagensNaOrdemPedida() throws Exception {
        when(repository.findAllById(any())).thenReturn(List.of(montagem(1, StatusMontagem.ABERTA, 3), montagem(2, StatusMontagem.CONCLUIDA, 0)));

        byte[] pdf = service.gerar(List.of(2L, 1L, 2L));
        String t = texto(pdf);

        assertThat(t).contains("C2 - Cliente 2", "Cidade: Cidade 2", "Data do acerto: Não definida", "Mostruário: Mostruario 2", "Nenhuma instrução cadastrada.");
        assertThat(t.indexOf("C2 - Cliente 2")).isLessThan(t.indexOf("C1 - Cliente 1"));
        assertThat(t).contains("INSTRUCAO 1-1", "INSTRUCAO 1-2", "INSTRUCAO 1-3");
        assertThat(paginas(pdf)).isEqualTo(1);
    }

    @Test
    void naoCortaUmaMontagemNoMeioDaPagina() throws Exception {
        List<MontagemMostruario> todas = new ArrayList<>();
        for (long i = 1; i <= 12; i++) todas.add(montagem(i, StatusMontagem.ABERTA, 8));
        when(repository.findAllById(any())).thenReturn(todas);

        byte[] pdf = service.gerar(todas.stream().map(MontagemMostruario::getId).toList());

        assertThat(paginas(pdf)).isGreaterThan(1);
        for (int p = 1; p <= paginas(pdf); p++) {
            String pagina = pagina(pdf, p);
            // toda montagem cujo cabeçalho está na página tem a última instrução na mesma página
            for (long i = 1; i <= 12; i++) {
                if (pagina.contains("C" + i + " - Cliente " + i)) assertThat(pagina).contains("INSTRUCAO " + i + "-8");
            }
        }
    }

    @Test
    void recusaCanceladasInexistentesELimite() {
        when(repository.findAllById(any())).thenReturn(List.of(montagem(1, StatusMontagem.CANCELADA, 1), montagem(2, StatusMontagem.CANCELADA, 1), montagem(3, StatusMontagem.ABERTA, 1)));
        assertThatThrownBy(() -> service.gerar(List.of(1L, 2L, 3L))).isInstanceOf(ItemInvalidoException.class)
                .hasMessage("As montagens 1, 2 estão CANCELADAS e não podem ter o relatório impresso.");
        assertThatThrownBy(() -> service.gerar(List.of(1L, 3L, 9L))).isInstanceOf(ObjetoNaoEncontradoException.class)
                .hasMessage("Montagem não encontrada. Id: 9");
        assertThatThrownBy(() -> service.gerar(List.of())).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> service.gerar(java.util.stream.LongStream.rangeClosed(1, 201).boxed().toList()))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("200");
    }

    @Test
    void dataDoAcertoVemDaAgendaPorMontagemENaoBloqueiaSemMarcador() throws Exception {
        MontagemMostruario a = montagem(1, StatusMontagem.ABERTA, 1);
        a.setDataEntrega(LocalDate.of(2026, 12, 10));
        MontagemMostruario b = montagem(2, StatusMontagem.ABERTA, 1);
        b.setDataEntrega(LocalDate.of(2026, 12, 11));
        MontagemMostruario semMarcador = montagem(3, StatusMontagem.ABERTA, 1);
        semMarcador.setDataEntrega(LocalDate.of(2026, 12, 12));
        MontagemMostruario marcadorSemAcerto = montagem(4, StatusMontagem.ABERTA, 1);
        marcadorSemAcerto.setDataEntrega(LocalDate.of(2026, 12, 13));
        when(repository.findAllById(any())).thenReturn(List.of(a, b, semMarcador, marcadorSemAcerto));
        when(agenda.findTrabalhaNasDatas(any())).thenReturn(List.of(marcador("2026-12-10", "2026-12-20"), marcador("2026-12-11", "2026-12-27"),
                marcador("2026-12-13", null)));

        String t = texto(service.gerar(List.of(1L, 2L, 3L, 4L))).replaceAll("\\s+", " ");

        assertThat(t).contains("Cidade: Cidade 1 Data do acerto: 20/12/2026", "Cidade: Cidade 2 Data do acerto: 27/12/2026",
                "Cidade: Cidade 3 Data do acerto: Não definida", "Cidade: Cidade 4 Data do acerto: Não definida");
        verify(agenda, times(1)).findTrabalhaNasDatas(any());
    }

    private static com.manager.app.agenda.AgendaMarcador marcador(String data, String acerto) {
        var m = new com.manager.app.agenda.AgendaMarcador();
        m.setData(LocalDate.parse(data));
        m.setTipo(com.manager.app.agenda.AgendaMarcadorTipo.TRABALHA);
        m.setDataAcerto(acerto == null ? null : LocalDate.parse(acerto));
        return m;
    }

    @Test
    void validacaoDaDataDaEtiquetaContinuaIgual() {
        var validacao = new MontagemValidation();
        assertThatThrownBy(() -> validacao.validarDataAcertoEtiqueta("")).hasMessage("Informe a data do acerto para imprimir a etiqueta.");
        assertThat(validacao.validarDataAcertoEtiqueta("2026-12-20")).isEqualTo(ACERTO);
    }

    // traços do separador pontilhado: o PDF define o tracejado com "[a b] fase d" (o "[] 0 d" é só o retorno ao traço contínuo)
    private static int tracejados(byte[] pdf, int pagina) throws Exception {
        String conteudo = new String(new PdfReader(pdf).getPageContent(pagina), java.nio.charset.StandardCharsets.ISO_8859_1);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[[^\\]]+\\]\\s*[\\d.]+\\s+d\\b").matcher(conteudo);
        int k = 0;
        while (m.find()) k++;
        return k;
    }

    private static int cabecalhos(byte[] pdf, int pagina) throws Exception {
        return pagina(pdf, pagina).split("Cidade:", -1).length - 1;
    }

    @Test
    void separadorPontilhadoSoEntreMontagensDaMesmaPagina() throws Exception {
        for (int quantidade : new int[]{1, 3, 12}) {
            List<MontagemMostruario> todas = new ArrayList<>();
            for (long i = 1; i <= quantidade; i++) todas.add(montagem(i, StatusMontagem.ABERTA, 8));
            when(repository.findAllById(any())).thenReturn(todas);

            byte[] pdf = service.gerar(todas.stream().map(MontagemMostruario::getId).toList());

            int total = 0;
            for (int p = 1; p <= paginas(pdf); p++) {
                // a primeira montagem de cada página não tem separador acima: n montagens na página = n - 1 separadores (nada no fim nem no topo)
                assertThat(tracejados(pdf, p)).as("%d montagens, página %d", quantidade, p).isEqualTo(cabecalhos(pdf, p) - 1);
                total += tracejados(pdf, p);
            }
            assertThat(total).isEqualTo(quantidade - paginas(pdf));
        }
    }

    @Test
    void marcaSeparadorSoNaPrimeiraLinhaDeMontagemQueNaoAbrePagina() {
        var linhas = new ArrayList<com.manager.app.montagem.dto.MontagemRelatorioLinhaDTO>();
        for (long id = 1; id <= 3; id++) linhas.addAll(service.linhasDe(montagem(id, StatusMontagem.ABERTA, 2), ACERTO));

        var marcadas = MontagemRelatorioService.marcarSeparadores(linhas, java.util.Set.of(3L));

        assertThat(marcadas).extracting(l -> l.getMontagemId() + ":" + l.getSeparador())
                .containsExactly("1:false", "1:false", "2:true", "2:false", "3:false", "3:false");
    }

    // imagens desenhadas na página (XObject do tipo Image)
    private static int imagens(byte[] pdf, int pagina) throws Exception {
        var recursos = new PdfReader(pdf).getPageN(pagina).getAsDict(com.lowagie.text.pdf.PdfName.RESOURCES);
        var xobjetos = recursos.getAsDict(com.lowagie.text.pdf.PdfName.XOBJECT);
        return xobjetos == null ? 0 : xobjetos.getKeys().size();
    }

    @Test
    void logoNoCabecalhoDeTodasAsPaginasSemQuebrarMontagens() throws Exception {
        List<MontagemMostruario> todas = new ArrayList<>();
        for (long i = 1; i <= 12; i++) todas.add(montagem(i, StatusMontagem.ABERTA, 8));
        when(repository.findAllById(any())).thenReturn(todas);

        byte[] pdf = service.gerar(todas.stream().map(MontagemMostruario::getId).toList());

        assertThat(paginas(pdf)).isGreaterThan(1);
        for (int p = 1; p <= paginas(pdf); p++) {
            assertThat(imagens(pdf, p)).as("logo na página %d", p).isGreaterThanOrEqualTo(1);
            String pagina = pagina(pdf, p);
            for (long i = 1; i <= 12; i++) {
                if (pagina.contains("C" + i + " - Cliente " + i)) assertThat(pagina).contains("INSTRUCAO " + i + "-8");
            }
            // o separador continua valendo com a logo: n montagens na página = n - 1 separadores
            assertThat(tracejados(pdf, p)).isEqualTo(cabecalhos(pdf, p) - 1);
        }
    }
}
