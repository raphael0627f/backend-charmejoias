package com.manager.app.usuario;

import com.manager.app.endereco.Endereco;
import com.manager.app.endereco.EnderecoService;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.shared.ModoBusca;
import com.manager.app.shared.specification.SpecificationUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UsuarioService {

    private final UsuarioRepository repository;
    private final PerfilRepository perfilRepository;
    private final EnderecoService enderecoService;
    private final UsuarioValidation validation;
    private final PasswordEncoder passwordEncoder;

    public Page<Usuario> findAll(String busca, ModoBusca modoBusca, Boolean ativo, Pageable pageable){
        Specification<Usuario> spec = comBusca(busca, modoBusca);

        // o super administrador não existe para os demais usuários
        if (!SuperAdmin.chamadorEhSuperAdmin()) {
            Specification<Usuario> semSuper = (root, query, cb) -> cb.or(cb.isNull(root.get("perfil")),
                    cb.notEqual(root.get("perfil").get("nome"), SuperAdmin.PERFIL));
            spec = SpecificationUtils.and(spec, semSuper);
        }

        if (ativo != null) {
            Specification<Usuario> ativoSpec = (root, query, cb) -> cb.equal(root.get("ativo"), ativo);
            spec = SpecificationUtils.and(spec, ativoSpec);
        }

        return repository.findAll(spec, pageable);
    }

    private Specification<Usuario> comBusca(String busca, ModoBusca modoBusca){
        if (busca == null || busca.isBlank()) return null;
        return (root, query, cb) -> cb.or(
                SpecificationUtils.likeIgnoreCase(cb, root.get("usuario"), busca, modoBusca),
                SpecificationUtils.likeIgnoreCase(cb, root.get("primeiroNome"), busca, modoBusca),
                SpecificationUtils.likeIgnoreCase(cb, root.get("sobrenome"), busca, modoBusca),
                SpecificationUtils.likeIgnoreCase(cb, root.get("email"), busca, modoBusca)
        );
    }

    public Usuario findById(UUID id){
        Usuario usuario = repository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Usuário não encontrado. Id: " + id));
        // super administrador: inexistente (404) para quem não é super administrador
        if (SuperAdmin.ehSuperAdmin(usuario) && !SuperAdmin.chamadorEhSuperAdmin()) {
            throw new ObjetoNaoEncontradoException("Usuário não encontrado. Id: " + id);
        }
        return usuario;
    }

    private Perfil resolverPerfil(Long perfilId){
        if (perfilId == null) return null;
        Perfil perfil = perfilRepository.findById(perfilId)
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Perfil não encontrado. Id: " + perfilId));
        // o perfil do super administrador não pode ser atribuído por quem não é super administrador (e tampouco pela API de usuários)
        if (SuperAdmin.ehSuperAdmin(perfil)) {
            throw new ObjetoNaoEncontradoException("Perfil não encontrado. Id: " + perfilId);
        }
        return perfil;
    }

    @Transactional
    public Usuario create(Usuario usuario, String senha, Long perfilId){
        validation.usuarioExistenteCreate(usuario.getUsuario());
        if (senha == null || senha.isBlank()) {
            throw new ItemInvalidoException("O campo Senha é obrigatório.");
        }

        usuario.setSenha(passwordEncoder.encode(senha));
        usuario.setPerfil(resolverPerfil(perfilId));

        if (usuario.getEndereco() != null) {
            usuario.getEndereco().setTelefone(null); // telefone do endereço só existe para clientes
            enderecoService.enriquecerIbge(usuario.getEndereco());
        }

        return repository.save(usuario);
    }

    @Transactional
    public Usuario update(Usuario usuario, String senha, Long perfilId){
        // primeiro a existência do alvo (404 para id inexistente ou do super administrador): só depois o conflito de login,
        // para que um id inexistente nunca revele, pelo 409, que o login pertence a uma conta oculta
        Usuario usuarioUpdate = this.findById(usuario.getId());
        // só quando o login muda: contas antigas que já coincidem continuam editáveis
        if (!java.util.Objects.equals(usuario.getUsuario(), usuarioUpdate.getUsuario())) {
            validation.usuarioExistenteUpdate(usuario.getUsuario(), usuario.getId());
        }
        exigirOutroSuperAdminAtivoSeNecessario(usuarioUpdate, usuario.isAtivo(), perfilId);

        usuarioUpdate.setUsuario(usuario.getUsuario());
        usuarioUpdate.setPrimeiroNome(usuario.getPrimeiroNome());
        usuarioUpdate.setSobrenome(usuario.getSobrenome());
        usuarioUpdate.setCpf(usuario.getCpf());
        usuarioUpdate.setDocumento(usuario.getDocumento());
        usuarioUpdate.setCelular(usuario.getCelular());
        usuarioUpdate.setEmail(usuario.getEmail());
        usuarioUpdate.setObservacao(usuario.getObservacao());
        usuarioUpdate.setAtivo(usuario.isAtivo());
        usuarioUpdate.setPerfil(resolverPerfil(perfilId));

        if (senha != null && !senha.isBlank()) {
            usuarioUpdate.setSenha(passwordEncoder.encode(senha));
        }

        sincronizarEndereco(usuarioUpdate, usuario.getEndereco());

        return usuarioUpdate;
    }

    // Usuario tem só um endereço (OneToOne), diferente da lista de Cliente - aqui é só
    // atualizar/criar/remover o único endereço conforme o que veio na requisição
    private void sincronizarEndereco(Usuario usuarioUpdate, Endereco enderecoRequest){
        if (enderecoRequest == null) {
            usuarioUpdate.setEndereco(null);
            return;
        }

        Endereco enderecoAtual = usuarioUpdate.getEndereco();
        if (enderecoAtual != null) {
            enderecoAtual.setLogradouro(enderecoRequest.getLogradouro());
            enderecoAtual.setNumero(enderecoRequest.getNumero());
            enderecoAtual.setComplemento(enderecoRequest.getComplemento());
            enderecoAtual.setBairro(enderecoRequest.getBairro());
            enderecoAtual.setMunicipio(enderecoRequest.getMunicipio());
            enderecoAtual.setUf(enderecoRequest.getUf());
            enderecoAtual.setCep(enderecoRequest.getCep());
            enderecoAtual.setIbge(enderecoRequest.getIbge());
            enderecoAtual.setPontoReferencia(enderecoRequest.getPontoReferencia());
            enderecoAtual.setDescricao(enderecoRequest.getDescricao());
            enderecoAtual.setLatitude(enderecoRequest.getLatitude());
            enderecoAtual.setLongitude(enderecoRequest.getLongitude());
            enderecoService.enriquecerIbge(enderecoAtual);
        } else {
            enderecoRequest.setTelefone(null); // telefone do endereço só existe para clientes
            enderecoService.enriquecerIbge(enderecoRequest);
            usuarioUpdate.setEndereco(enderecoRequest);
        }
    }

    // o último super administrador ativo não pode ser inativado nem trocar de perfil
    private void exigirOutroSuperAdminAtivoSeNecessario(Usuario alvo, boolean ficaAtivo, Long novoPerfilId) {
        if (!SuperAdmin.ehSuperAdmin(alvo) || !alvo.isAtivo()) return;
        boolean continuaSuper = novoPerfilId != null && novoPerfilId.equals(alvo.getPerfil().getId());
        if (ficaAtivo && continuaSuper) return;
        if (repository.countByPerfilNomeAndAtivoTrueAndIdNot(SuperAdmin.PERFIL, alvo.getId()) == 0) {
            throw new ItemInvalidoException("Não é possível inativar nem alterar o perfil do último super administrador.");
        }
    }

    @Transactional
    public Usuario activate(UUID id){
        Usuario usuario = this.findById(id);
        usuario.setAtivo(true);
        return usuario;
    }

    @Transactional
    public void deactivate(UUID id){
        Usuario usuario = this.findById(id);
        exigirOutroSuperAdminAtivoSeNecessario(usuario, false, null);
        usuario.setAtivo(false);
    }
}
