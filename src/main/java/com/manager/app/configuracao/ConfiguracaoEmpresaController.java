package com.manager.app.configuracao;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

// configuração da instalação, somente leitura; a segurança libera sem login apenas o GET da configuração e das imagens (os links exigem login)
@RestController
@RequestMapping("/configuracao-empresa")
@RequiredArgsConstructor
public class ConfiguracaoEmpresaController {

    private final ConfiguracaoEmpresaService service;
    private final ConfiguracaoLinkService linkService;

    @GetMapping
    public ResponseEntity<ConfiguracaoEmpresaDTO> obter() {
        return ResponseEntity.ok(service.obter());
    }

    // exige login e LINKS_VISUALIZAR (ou LINKS_GERENCIAR); lê dos links cadastrados pela tela (semente: app.links)
    @GetMapping("/links")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyAuthority('LINKS_VISUALIZAR','LINKS_GERENCIAR')")
    public ResponseEntity<List<ConfiguracaoEmpresaDTO.Link>> links() {
        return ResponseEntity.ok(linkService.visiveis());
    }

    @GetMapping("/logo")
    public ResponseEntity<byte[]> logo() {
        return imagem(service.logo());
    }

    @GetMapping("/icone")
    public ResponseEntity<byte[]> icone() {
        return imagem(service.icone());
    }

    @GetMapping("/favicon")
    public ResponseEntity<byte[]> favicon() {
        return imagem(service.favicon());
    }

    private static ResponseEntity<byte[]> imagem(Optional<ConfiguracaoEmpresaService.Imagem> imagem) {
        return imagem.map(i -> {
                    var resposta = ResponseEntity.ok().contentType(MediaType.parseMediaType(i.tipo()))
                            .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePublic());
                    // imagem do banco: ETag da assinatura do conteúdo (muda ao trocar); 304 quando o navegador já tem a atual
                    if (i.etag() != null) resposta.eTag("\"" + i.etag() + "\"");
                    return resposta.body(i.conteudo());
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
