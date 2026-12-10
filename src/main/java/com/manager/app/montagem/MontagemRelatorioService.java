package com.manager.app.montagem;

import com.manager.app.cliente.Cliente;
import com.manager.app.endereco.Endereco;
import com.manager.app.montagem.dto.MontagemRelatorioLinhaDTO;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import lombok.RequiredArgsConstructor;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// relatório PDF de montagens de kit: cada montagem com cliente, cidade, data do acerto, mostruário e as instruções com caixa de marcar.
// Uma montagem não é cortada entre páginas (o modelo mantém o grupo junto); montagem maior que uma página continua repetindo o cabeçalho.
@Service
@RequiredArgsConstructor
public class MontagemRelatorioService {

    static final int LIMITE = 200;
    static final String SEM_INSTRUCOES = "Nenhuma instrução cadastrada.";
    private static final String RELATORIO = "/reports/montagem/relMontagemKit.jasper";

    private final MontagemMostruarioRepository repository;

    @Transactional(readOnly = true)
    public byte[] gerar(List<Long> ids, LocalDate dataAcerto){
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
        for (Long id : ordem) linhas.addAll(linhasDe(porId.get(id), dataAcerto));
        return exportar(linhas);
    }

    List<MontagemRelatorioLinhaDTO> linhasDe(MontagemMostruario montagem, LocalDate dataAcerto){
        Cliente cliente = montagem.getCliente();
        Endereco principal = cliente == null ? null : MontagemEtiquetaService.enderecoPrincipal(cliente.getEnderecos());
        String codigo = cliente == null || cliente.getCodigo() == null ? "" : cliente.getCodigo();
        String nome = cliente == null || cliente.getNome() == null ? "" : cliente.getNome();
        String cidade = principal == null || principal.getMunicipio() == null ? "" : principal.getMunicipio();
        String acerto = MontagemEtiquetaService.formatarData(dataAcerto);
        String mostruario = montagem.getMostruario() == null || montagem.getMostruario().getDescricao() == null ? "" : montagem.getMostruario().getDescricao();

        List<MontagemRelatorioLinhaDTO> linhas = new ArrayList<>();
        for (MontagemInstrucao i : montagem.getInstrucoes()) {
            linhas.add(new MontagemRelatorioLinhaDTO(montagem.getId(), codigo, nome, cidade, acerto, mostruario,
                    i.getTexto() == null ? "" : i.getTexto(), i.isConcluida(), true));
        }
        if (linhas.isEmpty()) {
            linhas.add(new MontagemRelatorioLinhaDTO(montagem.getId(), codigo, nome, cidade, acerto, mostruario, SEM_INSTRUCOES, false, false));
        }
        return linhas;
    }

    private static String juntarIds(List<Long> ids){
        return ids.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    private byte[] exportar(List<MontagemRelatorioLinhaDTO> linhas){
        try (InputStream jasper = getClass().getResourceAsStream(RELATORIO)) {
            return JasperExportManager.exportReportToPdf(JasperFillManager.fillReport(jasper, new HashMap<>(), new JRBeanCollectionDataSource(linhas)));
        } catch (Exception e) {
            throw new RuntimeException("Erro ao gerar o relatório de montagens", e);
        }
    }
}
