package com.manager.app.acertojoia;

import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// QA pós-2H: relatório de acerto de joia inexistente é 404, não 500
class AcertoJoiaRelatorioInexistenteTest {

    @Test
    void relatorioDeAcertoInexistenteEhNaoEncontrado() throws Exception {
        var construtor = AcertoJoiaService.class.getDeclaredConstructors()[0];
        Object[] dependencias = java.util.Arrays.stream(construtor.getParameterTypes()).map(Mockito::mock).toArray();
        var service = (AcertoJoiaService) construtor.newInstance(dependencias);
        assertThatThrownBy(() -> service.gerarRelatorio(999L)).isInstanceOf(ObjetoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.gerarRelatorioFinal(999L)).isInstanceOf(ObjetoNaoEncontradoException.class);
    }
}
