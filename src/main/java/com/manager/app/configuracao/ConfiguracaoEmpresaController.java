package com.manager.app.configuracao;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Optional;

// configuração da instalação, pública (sem login) e somente leitura; a segurança libera apenas o GET destas rotas
@RestController
@RequestMapping("/configuracao-empresa")
@RequiredArgsConstructor
public class ConfiguracaoEmpresaController {

    private final ConfiguracaoEmpresaService service;

    @GetMapping
    public ResponseEntity<ConfiguracaoEmpresaDTO> obter() {
        return ResponseEntity.ok(service.obter());
    }

    @GetMapping("/logo")
    public ResponseEntity<byte[]> logo() {
        return imagem(service.logo());
    }

    @GetMapping("/icone")
    public ResponseEntity<byte[]> icone() {
        return imagem(service.icone());
    }

    private static ResponseEntity<byte[]> imagem(Optional<ConfiguracaoEmpresaService.Imagem> imagem) {
        return imagem.map(i -> ResponseEntity.ok().contentType(MediaType.parseMediaType(i.tipo()))
                        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePublic()).body(i.conteudo()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
