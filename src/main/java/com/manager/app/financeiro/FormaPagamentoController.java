package com.manager.app.financeiro;

import com.manager.app.configuracao.Modulo;
import com.manager.app.configuracao.ModuloAtivo;

import com.manager.app.financeiro.dto.CadastroSimplesRequestDTO;
import com.manager.app.financeiro.dto.CadastroSimplesResponseDTO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@ModuloAtivo(Modulo.FINANCEIRO)
@RestController
@RequiredArgsConstructor
@RequestMapping("/formas-pagamento")
public class FormaPagamentoController {

    private static final String CONSULTA = "hasAnyAuthority('CONTA_RECEBER_VISUALIZAR', 'CONTA_RECEBER_GERENCIAR', 'CONTA_RECEBER_RECEBER', 'CONTA_PAGAR_VISUALIZAR', 'CONTA_PAGAR_GERENCIAR', 'CONTA_PAGAR_PAGAR', 'CADASTRO_FINANCEIRO_GERENCIAR')";
    private static final String GERENCIA = "hasAuthority('CADASTRO_FINANCEIRO_GERENCIAR')";

    private final FormaPagamentoService service;

    @GetMapping
    @PreAuthorize(CONSULTA)
    public ResponseEntity<List<CadastroSimplesResponseDTO>> listar(@RequestParam(required = false) Boolean ativo,
                                                                   @RequestParam(required = false) String busca) {
        return ResponseEntity.ok(service.listar(ativo, busca));
    }

    @GetMapping("/{id}")
    @PreAuthorize(CONSULTA)
    public ResponseEntity<CadastroSimplesResponseDTO> obter(@PathVariable Long id) {
        return ResponseEntity.ok(service.obter(id));
    }

    @PostMapping
    @PreAuthorize(GERENCIA)
    public ResponseEntity<CadastroSimplesResponseDTO> criar(@RequestBody @Valid CadastroSimplesRequestDTO request) {
        CadastroSimplesResponseDTO forma = service.criar(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(forma.id()).toUri();
        return ResponseEntity.created(location).body(forma);
    }

    @PutMapping("/{id}")
    @PreAuthorize(GERENCIA)
    public ResponseEntity<CadastroSimplesResponseDTO> atualizar(@PathVariable Long id, @RequestBody @Valid CadastroSimplesRequestDTO request) {
        return ResponseEntity.ok(service.atualizar(id, request));
    }

    @PatchMapping("/{id}/ativar")
    @PreAuthorize(GERENCIA)
    public ResponseEntity<CadastroSimplesResponseDTO> ativar(@PathVariable Long id) {
        return ResponseEntity.ok(service.ativar(id));
    }

    @PatchMapping("/{id}/inativar")
    @PreAuthorize(GERENCIA)
    public ResponseEntity<CadastroSimplesResponseDTO> inativar(@PathVariable Long id) {
        return ResponseEntity.ok(service.inativar(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(GERENCIA)
    public ResponseEntity<Void> excluir(@PathVariable Long id) {
        service.excluir(id);
        return ResponseEntity.noContent().build();
    }
}
