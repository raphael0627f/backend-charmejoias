package com.manager.app.configuracao;

import com.manager.app.configuracao.dto.ConfiguracaoLinkDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// cadastro dos links úteis; só quem tem LINKS_GERENCIAR (a leitura da página continua em GET /configuracao-empresa/links)
@RestController
@RequestMapping("/configuracao-empresa/admin/links")
@PreAuthorize("hasAuthority('LINKS_GERENCIAR')")
@RequiredArgsConstructor
public class ConfiguracaoLinkAdminController {

    private final ConfiguracaoLinkService service;

    @GetMapping
    public ResponseEntity<List<ConfiguracaoLinkDTO.Item>> listar() {
        return ResponseEntity.ok(service.listarTodos());
    }

    @PostMapping
    public ResponseEntity<ConfiguracaoLinkDTO.Item> criar(@RequestBody ConfiguracaoLinkDTO.Request request, Authentication autenticacao) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.criar(request, autenticacao.getName()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ConfiguracaoLinkDTO.Item> atualizar(@PathVariable long id, @RequestBody ConfiguracaoLinkDTO.Request request, Authentication autenticacao) {
        return ResponseEntity.ok(service.atualizar(id, request, autenticacao.getName()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> excluir(@PathVariable long id, Authentication autenticacao) {
        service.excluir(id, autenticacao.getName());
        return ResponseEntity.noContent().build();
    }

    // corpo: { "ids": [ ...todos os ids, na nova ordem... ] }
    @PutMapping("/ordem")
    public ResponseEntity<List<ConfiguracaoLinkDTO.Item>> ordenar(@RequestBody ConfiguracaoLinkDTO.Ordem request, Authentication autenticacao) {
        return ResponseEntity.ok(service.ordenar(request.ids(), autenticacao.getName()));
    }
}
