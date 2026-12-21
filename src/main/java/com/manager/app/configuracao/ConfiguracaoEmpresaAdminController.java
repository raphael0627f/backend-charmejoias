package com.manager.app.configuracao;

import com.manager.app.configuracao.dto.ConfiguracaoAdminDTO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.stream.Collectors;

// configuração da empresa por tela (etapa 2H, fatia B). Quem entra precisa de ao menos uma das duas permissões; cada chave exige a sua:
// marca e empresa = CONFIGURACAO_EMPRESA_GERENCIAR; módulos e regras = CONFIGURACAO_SISTEMA_GERENCIAR (chave fora do papel = 403).
// O GET público /configuracao-empresa continua o mesmo e já reflete o que for gravado aqui.
@RestController
@RequiredArgsConstructor
@RequestMapping("/configuracao-empresa/admin")
@PreAuthorize("hasAnyAuthority('CONFIGURACAO_EMPRESA_GERENCIAR','CONFIGURACAO_SISTEMA_GERENCIAR')")
public class ConfiguracaoEmpresaAdminController {

    private final ConfiguracaoEmpresaAdminService service;

    @GetMapping
    public ResponseEntity<java.util.List<ConfiguracaoAdminDTO.Item>> listar(Authentication autenticacao) {
        return ResponseEntity.ok(service.listar(permissoes(autenticacao)));
    }

    @PutMapping
    public ResponseEntity<?> salvar(@RequestBody @Valid ConfiguracaoAdminDTO.AlteracaoRequest request, Authentication autenticacao) {
        return resposta(service.aplicar(request.alteracoes(), request.confirmar(), permissoes(autenticacao), autenticacao.getName()));
    }

    // volta a chave ao valor do arquivo; ?confirmar=true confirma quando isso desligar um módulo com dados
    @DeleteMapping("/{chave}")
    public ResponseEntity<?> restaurar(@PathVariable String chave, @RequestParam(defaultValue = "false") boolean confirmar, Authentication autenticacao) {
        return resposta(service.restaurar(chave, confirmar, permissoes(autenticacao), autenticacao.getName()));
    }

    @GetMapping("/historico")
    public ResponseEntity<Page<ConfiguracaoAdminDTO.Historico>> historico(@RequestParam(required = false) String chave,
                                                                          @PageableDefault(size = 20) Pageable pageable, Authentication autenticacao) {
        return ResponseEntity.ok(service.historico(chave, pageable, permissoes(autenticacao)));
    }

    private static ResponseEntity<?> resposta(ConfiguracaoEmpresaAdminService.Aplicacao aplicacao) {
        if (!aplicacao.avisos().isEmpty()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new ConfiguracaoAdminDTO.ConfirmacaoNecessaria(
                    "A alteração afeta dados existentes e precisa de confirmação. Nenhuma configuração foi gravada.", true, aplicacao.avisos()));
        }
        return ResponseEntity.ok(new ConfiguracaoAdminDTO.Resultado(aplicacao.itens()));
    }

    private static Set<String> permissoes(Authentication autenticacao) {
        return autenticacao.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
}
