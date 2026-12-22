package com.manager.app.categoria;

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
@RequestMapping(value="/categorias")
public class CategoriaController {


    private final CategoriaService service;
    private final CategoriaMapper mapper;

    @GetMapping
    @PreAuthorize(com.manager.app.security.Leitura.CATEGORIAS)
    public ResponseEntity<Page<CategoriaDTO>> findAll(
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) ModoBusca modoBusca,
            @PageableDefault(size = 20, sort = "id") Pageable pageable){
        return ResponseEntity.ok(service.findAll(busca, modoBusca, pageable).map(mapper::toDTO));
    }

    @GetMapping(value = "/{id}")
    @PreAuthorize(com.manager.app.security.Leitura.CATEGORIAS)
    public ResponseEntity<CategoriaDTO> findById(@PathVariable Long id){
        return ResponseEntity.ok(mapper.toDTO(service.findById(id)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('CATEGORIA_GERENCIAR')")
    public ResponseEntity<CategoriaDTO> create(@RequestBody @Valid CategoriaDTO categoriaDTO){
        Categoria categoria = service.create(mapper.toEntity(categoriaDTO));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(categoria.getId()).toUri();
        return ResponseEntity.created(location).body(mapper.toDTO(categoria));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('CATEGORIA_GERENCIAR')")
    public ResponseEntity<CategoriaDTO> update(@RequestBody @Valid CategoriaDTO categoriaDTO){
        Categoria categoria = service.update(mapper.toEntity(categoriaDTO));
        return ResponseEntity.ok(mapper.toDTO(categoria));
    }

    @PutMapping(value = "activate/{id}")
    @PreAuthorize("hasAuthority('CATEGORIA_GERENCIAR')")
    public ResponseEntity<CategoriaDTO> activate(@PathVariable Long id){
        return ResponseEntity.ok(mapper.toDTO(service.activate(id)));
    }

    @DeleteMapping(value = "/{id}")
    @PreAuthorize("hasAuthority('CATEGORIA_GERENCIAR')")
    public ResponseEntity<Void> delete(@PathVariable Long id){
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }
}
