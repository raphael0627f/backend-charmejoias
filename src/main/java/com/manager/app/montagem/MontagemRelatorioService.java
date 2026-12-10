package com.manager.app.montagem;

import com.manager.app.agenda.AgendaMarcador;
import com.manager.app.agenda.AgendaMarcadorRepository;
import com.manager.app.cliente.Cliente;
import com.manager.app.endereco.Endereco;
import com.manager.app.montagem.dto.MontagemRelatorioLinhaDTO;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import lombok.RequiredArgsConstructor;
import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintPage;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.util.JRLoader;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

// relatório PDF de montagens de kit: cada montagem com cliente, cidade, data do acerto, mostruário e as instruções com caixa de marcar.
// Uma montagem não é cortada entre páginas (o modelo mantém o grupo junto); montagem maior que uma página continua repetindo o cabeçalho.
@Service
@RequiredArgsConstructor
public class MontagemRelatorioService {

    static final int LIMITE = 200;
    static final String SEM_INSTRUCOES = "Nenhuma instrução cadastrada.";
    private static final String RELATORIO = "/reports/montagem/relMontagemKit.jasper";
    // a mesma logo dos relatórios de pedido (resources/images); se não existir, o relatório sai sem logo
    private static final String LOGO = "/images/logo_charme.png";

    static final String ACERTO_NAO_DEFINIDO = "Não definida";

    private final MontagemMostruarioRepository repository;
    private final AgendaMarcadorRepository agendaRepository;

    @Transactional(readOnly = true)
    public byte[] gerar(List<Long> ids){
        List<Long> ordem = new ArrayList<>(new LinkedHashSet<>(ids));
        if (ordem.isEmpty()) throw new ItemInvalidoException("Informe as montagens.");
        if (ordem.size() > LIMITE) throw new ItemInvalidoException("Informe no máximo " + LIMITE + " montagens por vez.");

        Map<Long, MontagemMostruario> porId = new HashMap<>();
        repository.findAllById(ordem).forEach(m -> porId.put(m.getId(), m));
        List<Long> inexistentes = ordem.stream().filter(id -> !porId.containsKey(id)).toList();
        if (!inexistentes.isEmpty()) {
            throw new ObjetoNaoEncontradoException(inexistentes.size() == 1 ? "Montagem não encontrada. Id: " + inexistentes.get(0)
                    : "Montagens não encontradas. Ids: " + juntarIds(inexistentes));
        }
        List<Long> canceladas = ordem.stream().filter(id -> porId.get(id).getStatus() == StatusMontagem.CANCELADA).toList();
        if (!canceladas.isEmpty()) {
            throw new ItemInvalidoException(canceladas.size() == 1
                    ? "A montagem " + canceladas.get(0) + " está CANCELADA e não pode ter o relatório impresso."
                    : "As montagens " + juntarIds(canceladas) + " estão CANCELADAS e não podem ter o relatório impresso.");
        }

        List<MontagemRelatorioLinhaDTO> linhas = new ArrayList<>();
        // data do acerto de cada montagem: a do marcador TRABALHA da agenda no dia da entrega (mesma sugestão do dialog da etiqueta); uma consulta só
        Map<LocalDate, LocalDate> acertoPorEntrega = new HashMap<>();
        List<LocalDate> entregas = porId.values().stream().map(MontagemMostruario::getDataEntrega).filter(java.util.Objects::nonNull).distinct().toList();
        if (!entregas.isEmpty()) {
            for (AgendaMarcador m : agendaRepository.findTrabalhaNasDatas(entregas)) {
                if (m.getDataAcerto() != null) acertoPorEntrega.put(m.getData(), m.getDataAcerto());
            }
        }
        for (Long id : ordem) {
            MontagemMostruario m = porId.get(id);
            linhas.addAll(linhasDe(m, m.getDataEntrega() == null ? null : acertoPorEntrega.get(m.getDataEntrega())));
        }
        return exportar(linhas);
    }

    // dataAcerto nula = sem sugestão na agenda: imprime "Não definida"
    List<MontagemRelatorioLinhaDTO> linhasDe(MontagemMostruario montagem, LocalDate dataAcerto){
        Cliente cliente = montagem.getCliente();
        Endereco principal = cliente == null ? null : MontagemEtiquetaService.enderecoPrincipal(cliente.getEnderecos());
        String codigo = cliente == null || cliente.getCodigo() == null ? "" : cliente.getCodigo();
        String nome = cliente == null || cliente.getNome() == null ? "" : cliente.getNome();
        String cidade = principal == null || principal.getMunicipio() == null ? "" : principal.getMunicipio();
        String acerto = dataAcerto == null ? ACERTO_NAO_DEFINIDO : MontagemEtiquetaService.formatarData(dataAcerto);
        String mostruario = montagem.getMostruario() == null || montagem.getMostruario().getDescricao() == null ? "" : montagem.getMostruario().getDescricao();

        List<MontagemRelatorioLinhaDTO> linhas = new ArrayList<>();
        for (MontagemInstrucao i : montagem.getInstrucoes()) {
            linhas.add(new MontagemRelatorioLinhaDTO(montagem.getId(), codigo, nome, cidade, acerto, mostruario,
                    i.getTexto() == null ? "" : i.getTexto(), i.isConcluida(), true, false));
        }
        if (linhas.isEmpty()) {
            linhas.add(new MontagemRelatorioLinhaDTO(montagem.getId(), codigo, nome, cidade, acerto, mostruario, SEM_INSTRUCOES, false, false, false));
        }
        return linhas;
    }

    private static String juntarIds(List<Long> ids){
        return ids.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    // O separador pontilhado vai entre montagens da mesma página: nunca antes da primeira nem no topo de uma página. O topo de página só se conhece
    // depois de paginar, então o relatório é preenchido uma vez com o separador em todas (menos a primeira), descobre-se quais montagens abrem
    // página e preenche-se de novo sem o separador nelas. O espaço do separador é reservado, então a paginação não muda entre as duas.
    private byte[] exportar(List<MontagemRelatorioLinhaDTO> linhas){
        try (InputStream jasper = getClass().getResourceAsStream(RELATORIO)) {
            JasperReport relatorio = (JasperReport) JRLoader.loadObject(jasper);
            byte[] logo = logo();
            List<MontagemRelatorioLinhaDTO> comSeparador = marcarSeparadores(linhas, Set.of());
            JasperPrint paginado = JasperFillManager.fillReport(relatorio, parametros(logo), new JRBeanCollectionDataSource(comSeparador));
            JasperPrint finalPrint = JasperFillManager.fillReport(relatorio, parametros(logo),
                    new JRBeanCollectionDataSource(marcarSeparadores(linhas, montagensQueAbremPagina(paginado))));
            return JasperExportManager.exportReportToPdf(finalPrint);
        } catch (Exception e) {
            throw new RuntimeException("Erro ao gerar o relatório de montagens", e);
        }
    }

    private byte[] logo() throws java.io.IOException {
        try (InputStream logo = getClass().getResourceAsStream(LOGO)) {
            return logo == null ? null : logo.readAllBytes();
        }
    }

    // cada preenchimento precisa de um fluxo novo da logo (o fluxo é consumido ao desenhar)
    private static Map<String, Object> parametros(byte[] logo){
        Map<String, Object> params = new HashMap<>();
        params.put("LOGO", logo == null ? null : new java.io.ByteArrayInputStream(logo));
        return params;
    }

    // separador na 1ª linha de cada montagem, menos a primeira do relatório e as que abrem página
    static List<MontagemRelatorioLinhaDTO> marcarSeparadores(List<MontagemRelatorioLinhaDTO> linhas, Set<Long> abremPagina){
        List<MontagemRelatorioLinhaDTO> resultado = new ArrayList<>();
        Long anterior = null;
        Long primeira = linhas.isEmpty() ? null : linhas.get(0).getMontagemId();
        for (MontagemRelatorioLinhaDTO l : linhas) {
            boolean inicio = !l.getMontagemId().equals(anterior);
            boolean separador = inicio && !l.getMontagemId().equals(primeira) && !abremPagina.contains(l.getMontagemId());
            resultado.add(new MontagemRelatorioLinhaDTO(l.getMontagemId(), l.getCodCliente(), l.getNomeCliente(), l.getCidadeCliente(), l.getDataAcerto(),
                    l.getMostruario(), l.getTexto(), l.getConcluida(), l.getComCaixa(), separador));
            anterior = l.getMontagemId();
        }
        return resultado;
    }

    // montagem cujo cabeçalho (âncora "m<id>") é o primeiro da página e que ainda não tinha aparecido: começa a página (a repetição do cabeçalho de uma
    // montagem que continua não conta)
    static Set<Long> montagensQueAbremPagina(JasperPrint print){
        Set<Long> abrem = new HashSet<>();
        Set<Long> vistas = new HashSet<>();
        for (JRPrintPage pagina : print.getPages()) {
            boolean primeiroDaPagina = true;
            for (JRPrintElement e : pagina.getElements()) {
                if (!(e instanceof JRPrintText texto) || texto.getAnchorName() == null || !texto.getAnchorName().startsWith("m")) continue;
                Long id = Long.valueOf(texto.getAnchorName().substring(1));
                if (vistas.add(id) && primeiroDaPagina) abrem.add(id);
                primeiroDaPagina = false;
            }
        }
        return abrem;
    }
}
