package com.manager.app.usuario;

import com.manager.app.shared.exception.ObjetoEmUsoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.shared.ModoBusca;
import com.manager.app.shared.specification.SpecificationUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PerfilService {

    private final PerfilRepository repository;
    private final UsuarioRepository usuarioRepository;
    private final PerfilValidation validation;

    public Page<Perfil> findAll(String busca, ModoBusca modoBusca, Pageable pageable){
        Specification<Perfil> spec = comBusca(busca, modoBusca);
        // o perfil do super administrador não existe para os demais usuários
        if (!SuperAdmin.chamadorEhSuperAdmin()) {
            Specification<Perfil> semSuper = (root, query, cb) -> cb.notEqual(root.get("nome"), SuperAdmin.PERFIL);
            spec = spec == null ? semSuper : spec.and(semSuper);
        }
        return repository.findAll(spec, pageable);
    }

    private Specification<Perfil> comBusca(String busca, ModoBusca modoBusca){
        if (busca == null || busca.isBlank()) return null;
        return (root, query, cb) -> SpecificationUtils.likeIgnoreCase(cb, root.get("nome"), busca, modoBusca);
    }

    public Perfil findById(Long id){
        Perfil perfil = repository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Perfil não encontrado. Id: " + id));
        if (SuperAdmin.ehSuperAdmin(perfil) && !SuperAdmin.chamadorEhSuperAdmin()) {
            throw new ObjetoNaoEncontradoException("Perfil não encontrado. Id: " + id);
        }
        return perfil;
    }

    // o perfil do super administrador é fixo: não se edita nem se exclui pela tela de perfis
    private static void exigirNaoSuperAdmin(Perfil perfil) {
        if (SuperAdmin.ehSuperAdmin(perfil)) {
            throw new com.manager.app.shared.exception.ItemInvalidoException("O perfil do super administrador não pode ser alterado nem excluído.");
        }
    }

    // o nome SUPER_ADMIN é reservado (não se cria nem se renomeia outro perfil com ele)
    private static void exigirNomeNaoReservado(String nome) {
        if (nome != null && SuperAdmin.PERFIL.equalsIgnoreCase(nome.trim())) {
            throw new com.manager.app.shared.exception.ItemInvalidoException("O nome de perfil informado é reservado pelo sistema.");
        }
    }

    // CONFIGURACAO_SISTEMA_GERENCIAR (módulos e regras) pertence ao super administrador: nenhum perfil comum pode recebê-la pela tela de perfis
    private static void exigirPermissoesPermitidas(Perfil perfil) {
        if (perfil.getPermissoes() != null && perfil.getPermissoes().contains(Permissao.CONFIGURACAO_SISTEMA_GERENCIAR)
                && !SuperAdmin.chamadorEhSuperAdmin()) {
            throw new com.manager.app.security.AcessoNegadoException("Você não tem permissão para conceder esta permissão.",
                    "CONFIGURACAO_SISTEMA_GERENCIAR só pode ser concedida ao super administrador");
        }
    }

    @Transactional
    public Perfil create(Perfil perfil){
        exigirNomeNaoReservado(perfil.getNome());
        validation.nomeExistenteCreate(perfil.getNome());
        exigirPermissoesPermitidas(perfil);
        return repository.save(perfil);
    }

    @Transactional
    public Perfil update(Perfil perfil){
        Perfil perfilUpdate = this.findById(perfil.getId());
        exigirNaoSuperAdmin(perfilUpdate);
        exigirNomeNaoReservado(perfil.getNome());
        validation.nomeExistenteUpdate(perfil.getNome(), perfil.getId());
        exigirPermissoesPermitidas(perfil);
        perfilUpdate.setNome(perfil.getNome());
        perfilUpdate.setPermissoes(perfil.getPermissoes());
        return perfilUpdate;
    }

    @Transactional
    public void delete(Long id){
        Perfil perfil = this.findById(id);
        exigirNaoSuperAdmin(perfil);
        if (usuarioRepository.existsByPerfil(perfil)) {
            throw new ObjetoEmUsoException("Não é possível excluir o perfil, pois ele está vinculado a um ou mais usuários. Id: " + id);
        }
        repository.delete(perfil);
    }
}
