package com.manager.app.infinitepay;

import com.manager.app.configuracao.ConfiguracaoEmpresaProperties;
import com.manager.app.configuracao.ConfiguracaoEmpresaResolver;
import com.manager.app.configuracao.ConfiguracaoTestes;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// Etapa 2H, fatia A: o agendador da fila existe sempre; o módulo InfinitePay é checado a cada ciclo (a propriedade
// app.infinitepay.fila-agendador-enabled continua decidindo, na subida, se o agendamento é iniciado)
class BaixaAutomaticaAgendadorModuloTest {

    private static ConfiguracaoEmpresaResolver config(boolean infinitepay) {
        ConfiguracaoEmpresaProperties arquivo = ConfiguracaoTestes.padrao();
        arquivo.getModulos().setInfinitepay(infinitepay);
        return ConfiguracaoEmpresaResolver.soArquivo(arquivo);
    }

    @Test
    void moduloDesligadoNaoBuscaAFila() {
        BaixaAutomaticaService servico = mock(BaixaAutomaticaService.class);
        InfinitePayAutomaticoService automatico = mock(InfinitePayAutomaticoService.class);
        new BaixaAutomaticaAgendador(servico, automatico, true, config(false)).executar();
        new BaixaAutomaticaAgendador(servico, automatico, true, config(false)).verificar();
        verify(servico, never()).sincronizar();
        verify(automatico, never()).intervaloFilaMinutos();
    }

    @Test
    void moduloLigadoBuscaAFila() {
        BaixaAutomaticaService servico = mock(BaixaAutomaticaService.class);
        new BaixaAutomaticaAgendador(servico, mock(InfinitePayAutomaticoService.class), true, config(true)).executar();
        verify(servico, times(1)).sincronizar();
    }
}
