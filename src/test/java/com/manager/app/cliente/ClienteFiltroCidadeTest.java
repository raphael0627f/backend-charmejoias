package com.manager.app.cliente;

import com.manager.app.cidade.Cidade;
import com.manager.app.cidade.CidadeService;
import com.manager.app.endereco.Endereco;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ClienteFiltroCidadeTest {

    @Mock ClienteRepository repository;
    @Mock CidadeService cidadeService;
    @InjectMocks ClienteService service;

    @Test
    void cidadeIdResolveOIbgeEAplicaOFiltroNaListagem() {
        Cidade c = new Cidade();
        c.setId(1004L);
        c.setIbge("3300407");
        when(cidadeService.findById(1004L)).thenReturn(c);
        when(repository.findAll(any(Specification.class), any(org.springframework.data.domain.Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        service.findAll(null, null, null, null, 1004L, PageRequest.of(0, 20));
        verify(cidadeService).findById(1004L);
        verify(repository).findAll(any(Specification.class), any(org.springframework.data.domain.Pageable.class));
    }

    @Test
    void semCidadeIdNaoConsultaCidades() {
        when(repository.findAll(any(Specification.class), any(org.springframework.data.domain.Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        service.findAll(null, null, null, null, PageRequest.of(0, 20));
        verifyNoInteractions(cidadeService);
    }

    @Test
    void cidadeInexistenteEhNaoEncontrada() {
        when(cidadeService.findById(9L)).thenThrow(new ObjetoNaoEncontradoException("Cidade não encontrada. Id: 9"));
        assertThrows(ObjetoNaoEncontradoException.class, () -> service.findAll(null, null, null, null, 9L, PageRequest.of(0, 20)));
        verifyNoInteractions(repository);
    }

    @Test
    void enderecoPrincipalDefineACidadeDoCliente() {
        Cliente cliente = new Cliente();
        Endereco secundario = new Endereco();
        secundario.setMunicipio("RESENDE");
        Endereco principal = new Endereco();
        principal.setPrincipal(true);
        principal.setMunicipio("BARRA MANSA");
        principal.setUf("RJ");
        cliente.setEnderecos(List.of(secundario, principal));
        assertEquals("BARRA MANSA", cliente.getEnderecoPrincipal().getMunicipio());
    }
}
