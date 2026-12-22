package com.manager.app.acertojoia;

import com.manager.app.acertojoia.dto.AcertoJoiaRequestDTO;
import com.manager.app.consignacao.Consignacao;
import com.manager.app.consignacao.ConsignacaoRepository;
import com.manager.app.consignacao.ConsignacaoService;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// uma consignação só pode entrar em um acerto de joia (criação e edição)
class AcertoJoiaConsignacaoUnicaTest {

    private final AcertoJoiaValidation validation = new AcertoJoiaValidation();

    @Test
    void criacaoRecusaConsignacaoJaUsadaEmOutroAcerto() {
        assertThatThrownBy(() -> validation.exigirConsignacaoLivre(9325L, List.of(7L), null))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A consignação 9325 já está incluída no acerto de joia 7.");
        assertThatCode(() -> validation.exigirConsignacaoLivre(9325L, List.of(), null)).doesNotThrowAnyException();
    }

    @Test
    void edicaoIgnoraOProprioAcertoMasRecusaOutro() {
        assertThatCode(() -> validation.exigirConsignacaoLivre(9325L, List.of(7L), 7L)).doesNotThrowAnyException();
        assertThatThrownBy(() -> validation.exigirConsignacaoLivre(9325L, List.of(7L, 9L), 7L))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A consignação 9325 já está incluída no acerto de joia 9.");
    }

    @Test
    void servicoDeCriacaoRecusaAntesDeGravar() {
        AcertoJoiaRepository repository = mock(AcertoJoiaRepository.class);
        ConsignacaoRepository consignacaoRepository = mock(ConsignacaoRepository.class);
        AcertoJoiaConsignacaoRepository itens = mock(AcertoJoiaConsignacaoRepository.class);
        Consignacao c = new Consignacao();
        c.setId(9325L);
        c.setCancelada(false);
        when(consignacaoRepository.findAllById(any())).thenAnswer(i -> ((Iterable<Long>) i.getArgument(0)).iterator().hasNext() ? List.of(c) : List.of());
        when(itens.acertosDaConsignacao(9325L)).thenReturn(List.of(7L));
        AcertoJoiaService service = new AcertoJoiaService(repository, consignacaoRepository, mock(ConsignacaoService.class), validation, itens,
                new com.manager.app.configuracao.ConfiguracaoEmpresaProperties());

        AcertoJoiaRequestDTO request = new AcertoJoiaRequestDTO();
        request.setConsignacoesIds(new ArrayList<>(List.of(9325L)));
        request.setMaletasIds(new ArrayList<>());
        request.setAcessoriosIds(new ArrayList<>());
        request.setConsignacaoesNovas(new ArrayList<>());

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A consignação 9325 já está incluída no acerto de joia 7.");
        Mockito.verify(repository, Mockito.never()).save(any());
    }

    @Test
    void mesmaConsignacaoNaMesmaRequisicaoEhRecusada() {
        assertThatThrownBy(() -> validation.exigirSemRepeticao(List.of(9343L), List.of(9343L), List.of()))
                .isInstanceOf(ItemInvalidoException.class)
                .hasMessage("A consignação 9343 foi informada mais de uma vez no acerto de joia.");
        assertThatThrownBy(() -> validation.exigirSemRepeticao(List.of(1L, 1L), List.of(), List.of()))
                .isInstanceOf(ItemInvalidoException.class);
        assertThatCode(() -> validation.exigirSemRepeticao(List.of(1L), List.of(2L), List.of(3L))).doesNotThrowAnyException();
    }
}
