package com.manager.app.endereco;

import com.manager.app.empresa.BrasilApiClient;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// telefone do endereço: trafega nos DTOs, é validado e só é gravado para clientes (EnderecoService.create, usado por empresa, o ignora)
class EnderecoTelefoneTest {

    private final EnderecoMapper mapper = new EnderecoMapperImpl();

    @Test
    void mapperLevaOTelefoneNosDoisSentidos() {
        EnderecoDTO dto = new EnderecoDTO();
        dto.setTelefone("11999998888");
        Endereco e = mapper.toEntity(dto);
        assertThat(e.getTelefone()).isEqualTo("11999998888");
        assertThat(mapper.toDTO(e).getTelefone()).isEqualTo("11999998888");
    }

    @Test
    void telefoneVazioViraNulo() {
        Endereco e = new Endereco();
        e.setTelefone("   ");
        assertThat(e.getTelefone()).isNull();
        e.setTelefone(null);
        assertThat(e.getTelefone()).isNull();
    }

    @Test
    void validaOTamanhoMaximo() {
        var validator = Validation.buildDefaultValidatorFactory().getValidator();
        EnderecoDTO dto = new EnderecoDTO();
        dto.setLogradouro("Rua"); dto.setBairro("B"); dto.setMunicipio("M"); dto.setUf("SP"); dto.setCep("13000000");
        dto.setTelefone("1".repeat(21));
        assertThat(validator.validate(dto)).extracting(v -> v.getMessage()).containsExactly("O telefone do endereço deve ter no máximo 20 caracteres.");
        dto.setTelefone("11999998888");
        assertThat(validator.validate(dto)).isEmpty();
    }

    @Test
    void servicoCreateDosOutrosCadastrosIgnoraOTelefone() {
        EnderecoRepository repo = mock(EnderecoRepository.class);
        when(repo.save(any(Endereco.class))).thenAnswer(i -> i.getArgument(0));
        EnderecoService service = new EnderecoService(repo, mock(BrasilApiClient.class));
        Endereco e = new Endereco();
        e.setTelefone("11999998888");
        e.setIbge("3509502");
        assertThat(service.create(e).getTelefone()).isNull();
    }
}
