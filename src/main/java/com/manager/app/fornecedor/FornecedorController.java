package com.manager.app.fornecedor;

import com.manager.app.shared.ModoBusca;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequiredArgsConstructor
@RequestMapping(value="/fornecedores")
public class FornecedorController {

    private final FornecedorService service;
    private final FornecedorMapper mapper;

    @GetMapping
    @PreAuthorize(com.manager.app.security.Leitura.FORNECEDORES)
    public ResponseEntity<Page<FornecedorDTO>> findAll(
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) ModoBusca modoBusca,
            @PageableDefault(size = 20, sort = "id") Pageable pageable){
        return ResponseEntity.ok(service.findAll(busca, modoBusca, pageable).map(mapper::toDTO));
    }

    @GetMapping(value = "/{id}")
    @PreAuthorize(com.manager.app.security.Leitura.FORNECEDORES)
    public ResponseEntity<FornecedorDTO> findById(@PathVariable Long id){
        return ResponseEntity.ok(mapper.toDTO(service.findById(id)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('FORNECEDOR_GERENCIAR')")
    public ResponseEntity<FornecedorDTO> create(@RequestBody @Valid FornecedorDTO fornecedorDTO){
        Fornecedor fornecedor = service.create(mapper.toEntity(fornecedorDTO));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(fornecedor.getId()).toUri();
        return ResponseEntity.created(location).body(mapper.toDTO(fornecedor));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('FORNECEDOR_GERENCIAR')")
    public ResponseEntity<FornecedorDTO> update(@RequestBody @Valid FornecedorDTO fornecedorDTO){
        Fornecedor fornecedor = service.update(mapper.toEntity(fornecedorDTO));
        return ResponseEntity.ok(mapper.toDTO(fornecedor));
    }

    @PutMapping(value = "/activate/{id}")
    @PreAuthorize("hasAuthority('FORNECEDOR_GERENCIAR')")
    public ResponseEntity<FornecedorDTO> activate(@PathVariable Long id){
        return ResponseEntity.ok(mapper.toDTO(service.activate(id)));
    }

    @DeleteMapping(value = "/{id}")
    @PreAuthorize("hasAuthority('FORNECEDOR_GERENCIAR')")
    public ResponseEntity<Void> delete(@PathVariable Long id){
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }
}
