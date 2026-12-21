package com.manager.app.configuracao;

import com.manager.app.configuracao.dto.ConfiguracaoAdminDTO.Alteracao;
import com.manager.app.security.AcessoNegadoException;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.usuario.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Etapa 2H, fatia B: papéis, validações (contraste, formato, dependências entre módulos), avisos com confirmação e origem dos valores
class ConfiguracaoEmpresaAdminServiceTest {

    private static final Set<String> ADMIN = Set.of("CONFIGURACAO_EMPRESA_GERENCIAR");
    private static final Set<String> SISTEMA = Set.of("CONFIGURACAO_SISTEMA_GERENCIAR");
    private static final Set<String> AMBAS = Set.of("CONFIGURACAO_EMPRESA_GERENCIAR", "CONFIGURACAO_SISTEMA_GERENCIAR");

    private final Map<String, String> linhas = new LinkedHashMap<>();
    private JdbcTemplate jdbc;
    private ConfiguracaoEmpresaGravacaoService gravacao;
    private ConfiguracaoEmpresaAdminService service;

    @BeforeEach
    void preparar() throws Exception {
        linhas.clear();
        jdbc = mock(JdbcTemplate.class);
        doAnswer(inv -> {
            RowCallbackHandler h = inv.getArgument(1);
            for (var e : linhas.entrySet()) {
                ResultSet rs = mock(ResultSet.class);
                when(rs.getString("chave")).thenReturn(e.getKey());
                when(rs.getString("valor")).thenReturn(e.getValue());
                h.processRow(rs);
            }
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class));
        ConfiguracaoEmpresaResolver resolver = new ConfiguracaoEmpresaResolver(jdbc);
        org.springframework.beans.BeanUtils.copyProperties(ConfiguracaoTestes.padrao(), resolver);
        resolver.afterPropertiesSet();
        gravacao = mock(ConfiguracaoEmpresaGravacaoService.class);
        service = new ConfiguracaoEmpresaAdminService(resolver, gravacao, jdbc, mock(UsuarioRepository.class));
    }

    private static Alteracao alt(String chave, String valor) {
        return new Alteracao(chave, valor);
    }

    // ---- o que cada papel enxerga ----

    @Test
    void adminSoEnxergaMarcaEEmpresa() {
        var itens = service.listar(ADMIN);
        assertThat(itens).isNotEmpty().allMatch(i -> i.grupo().equals("MARCA"));
        assertThat(itens).extracting("chave").contains("marca.cor-primaria", "empresa.nome").doesNotContain("modulos.joias", "regras.ncm-padrao");
    }

    @Test
    void sistemaSoEnxergaModulosERegras() {
        assertThat(service.listar(SISTEMA)).allMatch(i -> i.grupo().equals("MODULO") || i.grupo().equals("REGRA"));
        assertThat(service.listar(AMBAS)).hasSize(ChaveConfiguracao.values().length);
        assertThat(service.listar(Set.of())).isEmpty();
    }

    @Test
    void itemMostraOrigemEValorDoArquivo() {
        linhas.put("modulos.joias", "true");
        var joias = service.listar(SISTEMA).stream().filter(i -> i.chave().equals("modulos.joias")).findFirst().orElseThrow();
        assertThat(joias.valor()).isEqualTo("true");
        assertThat(joias.valorArquivo()).isEqualTo("false");
        assertThat(joias.origem()).isEqualTo("BANCO");
        var agenda = service.listar(SISTEMA).stream().filter(i -> i.chave().equals("modulos.agenda")).findFirst().orElseThrow();
        assertThat(agenda.origem()).isEqualTo("ARQUIVO");
        var fluxo = service.listar(SISTEMA).stream().filter(i -> i.chave().equals("modulos.fluxo-caixa")).findFirst().orElseThrow();
        assertThat(fluxo.dependeDe()).containsExactly("modulos.financeiro");
    }

    // ---- permissões por chave ----

    @Test
    void adminAlteraMarcaMasNaoModulosNemRegras() {
        var r = service.aplicar(List.of(alt("marca.cor-primaria", "#112233"), alt("empresa.nome", "Empresa de Teste")), false, ADMIN, "admin");
        assertThat(r.avisos()).isEmpty();
        verify(gravacao).gravar(anyMap(), any());
        assertThatThrownBy(() -> service.aplicar(List.of(alt("modulos.joias", "true")), false, ADMIN, "admin"))
                .isInstanceOf(AcessoNegadoException.class);
        assertThatThrownBy(() -> service.aplicar(List.of(alt("regras.ncm-padrao", "12345678")), false, ADMIN, "admin"))
                .isInstanceOf(AcessoNegadoException.class);
        assertThatThrownBy(() -> service.restaurar("modulos.joias", false, ADMIN, "admin")).isInstanceOf(AcessoNegadoException.class);
    }

    @Test
    void semPermissaoNenhumaAlteracaoPassaEUmaChaveForaDoPapelNaoGravaNada() {
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.cor-primaria", "#112233")), false, Set.of(), "x"))
                .isInstanceOf(AcessoNegadoException.class);
        // alteração mista: uma chave fora do papel recusa o conjunto inteiro
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.cor-primaria", "#112233"), alt("modulos.joias", "true")), false, ADMIN, "admin"))
                .isInstanceOf(AcessoNegadoException.class);
        verify(gravacao, never()).gravar(anyMap(), any());
    }

    // ---- validações ----

    @Test
    void chaveDesconhecidaERepetidaSaoRecusadas() {
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.inexistente", "x")), false, AMBAS, "u")).isInstanceOf(ItemInvalidoException.class)
                .hasMessageContaining("Configuração desconhecida");
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.cor-primaria", "#112233"), alt("marca.cor-primaria", "#223344")), false, ADMIN, "u"))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("mais de uma vez");
    }

    @Test
    void corPrimariaEscuraExigeContrasteMinimoComOFundoBranco() {
        // a escura da Charme e a da Beijo passam; a cor primária da Beijo (clara demais para texto) não
        service.aplicar(List.of(alt("marca.cor-primaria-escura", "#7A5C00")), false, ADMIN, "u");
        service.aplicar(List.of(alt("marca.cor-primaria-escura", "#e8004f")), false, ADMIN, "u");
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.cor-primaria-escura", "#ff0a5e")), false, ADMIN, "u"))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("contraste mínimo de 4,5:1");
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.cor-primaria-escura", "#ffffff")), false, ADMIN, "u"))
                .isInstanceOf(ItemInvalidoException.class);
        // cor primária e secundária só exigem formato
        service.aplicar(List.of(alt("marca.cor-primaria", "#ffff00"), alt("marca.cor-secundaria", "#90573f")), false, ADMIN, "u");
    }

    @Test
    void formatosInvalidosSaoRecusadosComMensagemFormal() {
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.cor-primaria", "azul")), false, ADMIN, "u"))
                .hasMessage("A cor informada para \"Cor primária\" deve estar no formato #rrggbb.");
        assertThatThrownBy(() -> service.aplicar(List.of(alt("regras.ncm-padrao", "123")), false, SISTEMA, "u"))
                .hasMessage("O NCM padrão deve ter exatamente 8 dígitos.");
        assertThatThrownBy(() -> service.aplicar(List.of(alt("regras.unidade-padrao", "unidade longa")), false, SISTEMA, "u"))
                .hasMessage("A unidade padrão deve ter de 1 a 6 letras.");
        assertThatThrownBy(() -> service.aplicar(List.of(alt("modulos.joias", "sim")), false, SISTEMA, "u"))
                .hasMessage("O valor de \"Joias (cadastro e acerto de joias)\" deve ser verdadeiro ou falso.");
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.titulo-aba", " ")), false, ADMIN, "u")).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> service.aplicar(List.of(alt("marca.titulo-aba", "x".repeat(81))), false, ADMIN, "u")).isInstanceOf(ItemInvalidoException.class);
    }

    // ---- dependências entre módulos ----

    @Test
    void desligarFinanceiroComFluxoDeCaixaOuInfinitePayLigadosEInvalido() {
        assertThatThrownBy(() -> service.aplicar(List.of(alt("modulos.financeiro", "false")), true, SISTEMA, "u"))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("depende do módulo \"Financeiro\"");
        verify(gravacao, never()).gravar(anyMap(), any());
        // desligando juntos, a combinação é válida
        service.aplicar(List.of(alt("modulos.financeiro", "false"), alt("modulos.fluxo-caixa", "false"), alt("modulos.infinitepay", "false")), true, SISTEMA, "u");
        verify(gravacao).gravar(anyMap(), any());
    }

    @Test
    void ligarModuloDependenteComORequisitoDesligadoEInvalido() {
        linhas.put("modulos.financeiro", "false");
        linhas.put("modulos.fluxo-caixa", "false");
        assertThatThrownBy(() -> service.aplicar(List.of(alt("modulos.fluxo-caixa", "true")), false, SISTEMA, "u"))
                .isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> service.aplicar(List.of(alt("modulos.montagem", "true"), alt("modulos.pedidos", "false")), false, SISTEMA, "u"))
                .isInstanceOf(ItemInvalidoException.class).hasMessageContaining("Pedidos");
    }

    // ---- avisos com confirmação (nunca apaga dados) ----

    @Test
    void desligarModuloComDadosExigeConfirmacaoENaoGravaSemEla() {
        when(jdbc.queryForObject(contains("FROM conta_receber WHERE"), eq(Long.class))).thenReturn(3L);
        when(jdbc.queryForObject(contains("FROM conta_pagar WHERE"), eq(Long.class))).thenReturn(2L);
        var r = service.aplicar(List.of(alt("modulos.financeiro", "false"), alt("modulos.fluxo-caixa", "false"), alt("modulos.infinitepay", "false")),
                false, SISTEMA, "u");
        assertThat(r.itens()).isEmpty();
        assertThat(r.avisos()).hasSize(1);
        assertThat(r.avisos().get(0).mensagem()).contains("3 título(s) a receber").contains("2 título(s) a pagar").contains("não serão apagados");
        verify(gravacao, never()).gravar(anyMap(), any());

        var confirmado = service.aplicar(List.of(alt("modulos.financeiro", "false"), alt("modulos.fluxo-caixa", "false"), alt("modulos.infinitepay", "false")),
                true, SISTEMA, "u");
        assertThat(confirmado.avisos()).isEmpty();
        verify(gravacao).gravar(anyMap(), any());
    }

    @Test
    void desligarModuloSemDadosGravaDireto() {
        var r = service.aplicar(List.of(alt("modulos.spc", "false")), false, SISTEMA, "u");
        assertThat(r.avisos()).isEmpty();
        verify(gravacao).gravar(anyMap(), any());
    }

    @Test
    void desligarBackupAvisaSempreEJoiasContaConsignacoesPedidosEAcertos() {
        linhas.put("modulos.joias", "true");
        var backup = service.aplicar(List.of(alt("modulos.backup", "false")), false, SISTEMA, "u");
        assertThat(backup.avisos().get(0).mensagem()).contains("backup automático diário deixará de ser executado");

        when(jdbc.queryForObject(contains("FROM consignacoes"), eq(Long.class))).thenReturn(5L);
        when(jdbc.queryForObject(contains("FROM pedidos WHERE tipo"), eq(Long.class))).thenReturn(4L);
        when(jdbc.queryForObject(contains("FROM acertos_joia"), eq(Long.class))).thenReturn(1L);
        var joias = service.aplicar(List.of(alt("modulos.joias", "false")), false, SISTEMA, "u");
        assertThat(joias.avisos().get(0).mensagem()).contains("5 consignação(ões)").contains("4 pedido(s)").contains("1 acerto(s) de joia");
    }

    @Test
    void ligarModuloOuAlterarMarcaNaoGeraAviso() {
        var r = service.aplicar(List.of(alt("modulos.joias", "true")), false, SISTEMA, "u");
        assertThat(r.avisos()).isEmpty();
        assertThat(service.aplicar(List.of(alt("marca.titulo-aba", "ERP Teste")), false, ADMIN, "u").avisos()).isEmpty();
    }

    @Test
    void restaurarModuloQueDesligariaModuloComDadosTambemExigeConfirmacao() {
        // arquivo = ligado, banco = desligado: restaurar liga (sem aviso). Arquivo = desligado (joias), banco = ligado: restaurar desliga
        linhas.put("modulos.joias", "true");
        when(jdbc.queryForObject(contains("FROM consignacoes"), eq(Long.class))).thenReturn(2L);
        var r = service.restaurar("modulos.joias", false, SISTEMA, "u");
        assertThat(r.avisos()).hasSize(1);
        verify(gravacao, never()).restaurar(any(), any());
        service.restaurar("modulos.joias", true, SISTEMA, "u");
        verify(gravacao).restaurar(eq(ChaveConfiguracao.MODULO_JOIAS), any());
    }

    @Test
    void contrasteSegueAFormulaWcagDoFrontend() {
        assertThat(ContrasteCor.razao("#000000", "#ffffff")).isEqualTo(21.0, org.assertj.core.data.Offset.offset(0.001));
        assertThat(ContrasteCor.razao("#ffffff", "#ffffff")).isEqualTo(1.0, org.assertj.core.data.Offset.offset(0.001));
        assertThat(ContrasteCor.razao("#e8004f", "#ffffff")).isGreaterThan(4.5);
        assertThat(ContrasteCor.razao("#ff0a5e", "#ffffff")).isLessThan(4.5);
    }
}
