package com.manager.app.usuario;

import com.manager.app.usuario.dto.UsuarioResumoDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Named;

// usado como "uses" pelos mappers de qualquer outro modulo que precise expor
// createdBy/updatedBy (Usuario -> UsuarioResumoDTO) nas respostas
@Mapper(componentModel = "spring")
public interface UsuarioResumoMapper {

    @Named("bruto")
    UsuarioResumoDTO mapear(Usuario usuario);

    // o super administrador nunca aparece (createdBy/updatedBy) para quem não é super administrador: vira o texto neutro "Sistema", sem id
    default UsuarioResumoDTO toResumoDTO(Usuario usuario) {
        if (usuario == null) return null;
        if (SuperAdmin.ehSuperAdmin(usuario) && !SuperAdmin.chamadorEhSuperAdmin()) {
            UsuarioResumoDTO neutro = new UsuarioResumoDTO();
            neutro.setUsuario(SuperAdmin.NOME_NEUTRO);
            neutro.setPrimeiroNome(SuperAdmin.NOME_NEUTRO);
            return neutro;
        }
        return mapear(usuario);
    }
}
