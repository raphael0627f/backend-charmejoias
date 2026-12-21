package com.manager.app.configuracao;

import com.manager.app.backup.BackupScheduler;
import com.manager.app.backup.BackupService;
import com.manager.app.financeiro.ContaPagarRecorrenciaScheduler;
import com.manager.app.financeiro.ContaPagarRecorrenciaService;
import com.manager.app.notafiscal.NotaFiscalRepository;
import com.manager.app.notafiscal.NotaFiscalService;
import com.manager.app.notafiscal.NotaFiscalStatusScheduler;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.handler.RestExceptionHandler;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Etapa 2H, fatia A: o resolver mescla o arquivo (padrão) com configuracao_empresa (banco vale sobre o arquivo); sem linhas, tudo igual a antes
class ConfiguracaoEmpresaResolverTest {

    // banco falso: devolve as linhas informadas (chave -> valor) à consulta do resolver
    private static JdbcTemplate bancoComLinhas(Map<String, String> linhas) throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        Mockito.doAnswer(inv -> {
            RowCallbackHandler h = inv.getArgument(1);
            for (var e : linhas.entrySet()) {
                ResultSet rs = mock(ResultSet.class);
                when(rs.getString("chave")).thenReturn(e.getKey());
                when(rs.getString("valor")).thenReturn(e.getValue());
                h.processRow(rs);
            }
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class));
        return jdbc;
    }

    private static ConfiguracaoEmpresaResolver resolver(JdbcTemplate jdbc, ConfiguracaoEmpresaProperties arquivo) {
        ConfiguracaoEmpresaResolver r = new ConfiguracaoEmpresaResolver(jdbc);
        org.springframework.beans.BeanUtils.copyProperties(arquivo, r);
        r.afterPropertiesSet();
        return r;
    }

    // ---- regressão: tabela vazia = exatamente o que o arquivo já entregava (perfil padrão e beijo) ----

    @Test
    void tabelaVaziaDevolveMesmaSaidaDoArquivoNoPerfilPadrao() throws Exception {
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.padrao();
        var esperado = new ConfiguracaoEmpresaService(arquivo, new DefaultResourceLoader()).obter();
        var obtido = new ConfiguracaoEmpresaService(resolver(bancoComLinhas(Map.of()), arquivo), new DefaultResourceLoader()).obter();
        assertThat(obtido).isEqualTo(esperado);
    }

    @Test
    void tabelaVaziaDevolveMesmaSaidaDoArquivoNoPerfilBeijo() throws Exception {
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.comPerfil("beijo");
        var esperado = new ConfiguracaoEmpresaService(arquivo, new DefaultResourceLoader()).obter();
        var obtido = new ConfiguracaoEmpresaService(resolver(bancoComLinhas(Map.of()), arquivo), new DefaultResourceLoader()).obter();
        assertThat(obtido).isEqualTo(esperado);
        assertThat(obtido.modulos().joias()).isTrue();
    }

    @Test
    void semBancoValeSoOArquivo() {
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.padrao();
        ConfiguracaoEmpresaResolver r = ConfiguracaoEmpresaResolver.soArquivo(arquivo);
        assertThat(new ConfiguracaoEmpresaService(r, new DefaultResourceLoader()).obter())
                .isEqualTo(new ConfiguracaoEmpresaService(arquivo, new DefaultResourceLoader()).obter());
    }

    // ---- precedência banco sobre arquivo ----

    @Test
    void valorDoBancoSobrescreveOArquivoEOQueNaoTemLinhaContinuaDoArquivo() throws Exception {
        Map<String, String> linhas = new LinkedHashMap<>();
        linhas.put("modulos.joias", "true");
        linhas.put("modulos.backup", "false");
        linhas.put("regras.ncm-padrao", "12345678");
        linhas.put("marca.cor-primaria", "#112233");
        linhas.put("empresa.nome", "Empresa de Teste");
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.padrao();
        ConfiguracaoEmpresaResolver r = resolver(bancoComLinhas(linhas), arquivo);

        assertThat(r.getModulos().isJoias()).isTrue();
        assertThat(r.getModulos().ativo(Modulo.BACKUP)).isFalse();
        assertThat(r.getRegras().getNcmPadrao()).isEqualTo("12345678");
        assertThat(r.getMarca().getCorPrimaria()).isEqualTo("#112233");
        assertThat(r.getEmpresa().getNome()).isEqualTo("Empresa de Teste");
        // sem linha: arquivo
        assertThat(r.getModulos().isFinanceiro()).isEqualTo(arquivo.getModulos().isFinanceiro());
        assertThat(r.getMarca().getCorPrimariaEscura()).isEqualTo(arquivo.getMarca().getCorPrimariaEscura());
        assertThat(r.valorDoArquivo(ChaveConfiguracao.MODULO_JOIAS)).isEqualTo("false");
        assertThat(r.valorEfetivo(ChaveConfiguracao.MODULO_JOIAS)).isEqualTo("true");
        // o objeto do arquivo não foi alterado
        assertThat(arquivo.getModulos().isJoias()).isFalse();
    }

    @Test
    void linhaInvalidaOuDeChaveDesconhecidaEIgnorada() throws Exception {
        Map<String, String> linhas = new LinkedHashMap<>();
        linhas.put("modulos.joias", "talvez");
        linhas.put("marca.cor-primaria", "vermelho");
        linhas.put("regras.ncm-padrao", "123");
        linhas.put("chave.inexistente", "x");
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.padrao();
        ConfiguracaoEmpresaResolver r = resolver(bancoComLinhas(linhas), arquivo);
        assertThat(new ConfiguracaoEmpresaService(r, new DefaultResourceLoader()).obter())
                .isEqualTo(new ConfiguracaoEmpresaService(arquivo, new DefaultResourceLoader()).obter());
    }

    @Test
    void falhaAoLerOBancoUsaOArquivo() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        Mockito.doThrow(new org.springframework.dao.DataAccessResourceFailureException("sem tabela"))
                .when(jdbc).query(anyString(), any(RowCallbackHandler.class));
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.padrao();
        ConfiguracaoEmpresaResolver r = resolver(jdbc, arquivo);
        assertThat(r.getModulos().isBackup()).isEqualTo(arquivo.getModulos().isBackup());
        assertThat(r.getMarca().getCorPrimaria()).isEqualTo(arquivo.getMarca().getCorPrimaria());
    }

    // ---- aplicação sem reiniciar ----

    @Test
    void snapshotEmCacheEInvalidadoAoSalvar() throws Exception {
        Map<String, String> linhas = new LinkedHashMap<>();
        JdbcTemplate jdbc = bancoComLinhas(linhas);
        ConfiguracaoEmpresaResolver r = resolver(jdbc, ConfiguracaoTestes.padrao());

        assertThat(r.getModulos().isAgenda()).isTrue();
        linhas.put("modulos.agenda", "false");
        // dentro do TTL e sem invalidar: continua o snapshot anterior (uma única consulta)
        assertThat(r.getModulos().isAgenda()).isTrue();
        verify(jdbc, times(1)).query(anyString(), any(RowCallbackHandler.class));

        r.invalidar();
        assertThat(r.getModulos().isAgenda()).isFalse();
        verify(jdbc, times(2)).query(anyString(), any(RowCallbackHandler.class));
    }

    @RestController
    @ModuloAtivo(Modulo.AGENDA)
    static class AgendaFalsaController {
        @GetMapping("/agenda-falsa")
        public String ok() {
            return "ok";
        }
    }

    @Test
    void moduloDesligadoPorTelaResponde404SemReiniciar() throws Exception {
        Map<String, String> linhas = new LinkedHashMap<>();
        ConfiguracaoEmpresaResolver r = resolver(bancoComLinhas(linhas), ConfiguracaoTestes.padrao());
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AgendaFalsaController())
                .setControllerAdvice(new RestExceptionHandler()).addInterceptors(new ModuloAtivoInterceptor(r)).build();

        mvc.perform(get("/agenda-falsa")).andExpect(status().isOk());
        linhas.put("modulos.agenda", "false");
        r.invalidar();
        mvc.perform(get("/agenda-falsa")).andExpect(status().isNotFound());
        linhas.remove("modulos.agenda");
        r.invalidar();
        mvc.perform(get("/agenda-falsa")).andExpect(status().isOk());
    }

    // ---- gravação com histórico ----

    @Test
    void gravarInsereValorEAuditoriaEInvalidaOSnapshot() throws Exception {
        JdbcTemplate jdbc = bancoComLinhas(new LinkedHashMap<>());
        ConfiguracaoEmpresaResolver r = resolver(jdbc, ConfiguracaoTestes.padrao());
        var servico = new ConfiguracaoEmpresaGravacaoService(jdbc, r);
        UUID usuario = UUID.randomUUID();

        servico.gravar(Map.of(ChaveConfiguracao.MODULO_JOIAS, "true"), usuario);

        verify(jdbc, times(2)).update(anyString(), any(Object[].class));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO configuracao_empresa "), org.mockito.ArgumentMatchers.eq("modulos.joias"),
                org.mockito.ArgumentMatchers.eq("true"), org.mockito.ArgumentMatchers.eq("BOOLEAN"), org.mockito.ArgumentMatchers.eq(usuario));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("configuracao_empresa_auditoria"), org.mockito.ArgumentMatchers.eq("modulos.joias"),
                org.mockito.ArgumentMatchers.eq("false"), org.mockito.ArgumentMatchers.eq("true"), org.mockito.ArgumentMatchers.eq(usuario));
    }

    @Test
    void gravarMesmoValorEmVigorNaoGeraRegistro() throws Exception {
        JdbcTemplate jdbc = bancoComLinhas(new LinkedHashMap<>());
        var servico = new ConfiguracaoEmpresaGravacaoService(jdbc, resolver(jdbc, ConfiguracaoTestes.padrao()));
        servico.gravar(Map.of(ChaveConfiguracao.MODULO_JOIAS, "false"), UUID.randomUUID());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void gravarValorForaDoFormatoERecusado() throws Exception {
        JdbcTemplate jdbc = bancoComLinhas(new LinkedHashMap<>());
        var servico = new ConfiguracaoEmpresaGravacaoService(jdbc, resolver(jdbc, ConfiguracaoTestes.padrao()));
        assertThatThrownBy(() -> servico.gravar(Map.of(ChaveConfiguracao.MARCA_COR_PRIMARIA, "azul"), UUID.randomUUID()))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("Cor primária");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void restaurarApagaALinhaERegistraAuditoria() throws Exception {
        Map<String, String> linhas = new LinkedHashMap<>();
        linhas.put("modulos.joias", "true");
        JdbcTemplate jdbc = bancoComLinhas(linhas);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        var servico = new ConfiguracaoEmpresaGravacaoService(jdbc, resolver(jdbc, ConfiguracaoTestes.padrao()));
        UUID usuario = UUID.randomUUID();

        servico.restaurar(ChaveConfiguracao.MODULO_JOIAS, usuario);

        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("DELETE FROM configuracao_empresa"), org.mockito.ArgumentMatchers.eq("modulos.joias"));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("'RESTAURADO'"), org.mockito.ArgumentMatchers.eq("modulos.joias"),
                org.mockito.ArgumentMatchers.eq("true"), org.mockito.ArgumentMatchers.eq(usuario));
    }

    @Test
    void catalogoTemChavesUnicasEUmaChavePorModulo() {
        var chaves = java.util.Arrays.stream(ChaveConfiguracao.values()).map(ChaveConfiguracao::chave).toList();
        assertThat(chaves).doesNotHaveDuplicates();
        for (Modulo m : Modulo.values()) {
            assertThat(ChaveConfiguracao.valueOf("MODULO_" + m.name())).isNotNull();
        }
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.padrao();
        ConfiguracaoEmpresaResolver r = ConfiguracaoEmpresaResolver.soArquivo(arquivo);
        // todo valor de arquivo do perfil padrão tem formato aceito pela própria chave (exceto cor secundária, que a Charme não define)
        for (ChaveConfiguracao c : ChaveConfiguracao.values()) {
            String v = r.valorDoArquivo(c);
            if (c == ChaveConfiguracao.MARCA_COR_SECUNDARIA || c == ChaveConfiguracao.REGRA_UNIDADE_PADRAO && (v == null || v.isEmpty())) continue;
            assertThat(c.valido(v)).as(c.chave()).isTrue();
        }
    }

    // ---- agendadores: o bean existe sempre; a checagem do módulo é em tempo de execução ----

    private static ConfiguracaoEmpresaResolver comModulosDesligados(java.util.function.Consumer<ConfiguracaoEmpresaProperties.Modulos> ajuste) throws Exception {
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.padrao();
        ajuste.accept(arquivo.getModulos());
        return resolver(bancoComLinhas(Map.of()), arquivo);
    }

    @Test
    void backupDesligadoNaoExecuta() throws Exception {
        BackupService backup = mock(BackupService.class);
        new BackupScheduler(backup, comModulosDesligados(m -> m.setBackup(false))).backupDiario();
        verify(backup, never()).executar(anyString());
        new BackupScheduler(backup, comModulosDesligados(m -> { })).backupDiario();
        verify(backup, times(1)).executar(BackupService.ORIGEM_AUTOMATICO);
    }

    @Test
    void statusDeNotaFiscalDesligadoNaoConsulta() throws Exception {
        NotaFiscalRepository repo = mock(NotaFiscalRepository.class);
        new NotaFiscalStatusScheduler(repo, mock(NotaFiscalService.class), comModulosDesligados(m -> m.setNotaFiscal(false))).consultarNotasPendentes();
        verify(repo, never()).findAllByStatusIn(any());
        new NotaFiscalStatusScheduler(repo, mock(NotaFiscalService.class), comModulosDesligados(m -> { })).consultarNotasPendentes();
        verify(repo, times(1)).findAllByStatusIn(any());
    }

    @Test
    void recorrenciaFinanceiraDesligadaNaoGera() throws Exception {
        ContaPagarRecorrenciaService servico = mock(ContaPagarRecorrenciaService.class);
        new ContaPagarRecorrenciaScheduler(servico, comModulosDesligados(m -> m.setFinanceiro(false))).completarJanela();
        verify(servico, never()).completarJanela(any());
        new ContaPagarRecorrenciaScheduler(servico, comModulosDesligados(m -> { })).completarJanela();
        verify(servico, times(1)).completarJanela(any());
    }
}
