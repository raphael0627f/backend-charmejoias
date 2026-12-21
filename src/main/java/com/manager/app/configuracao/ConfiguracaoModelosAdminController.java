package com.manager.app.configuracao;

import com.manager.app.configuracao.ConfiguracaoModelosAdminService.*;
import com.manager.app.shared.exception.ItemInvalidoException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

// etiquetas e impressos por tela (mesma permissão da marca); a prévia usa só dados fictícios
@RestController
@RequestMapping("/configuracao-empresa/admin")
@PreAuthorize("hasAuthority('CONFIGURACAO_EMPRESA_GERENCIAR')")
@RequiredArgsConstructor
public class ConfiguracaoModelosAdminController {

    private final ConfiguracaoModelosAdminService service;

    // ---- etiquetas ----

    @GetMapping("/etiquetas")
    public ResponseEntity<EtiquetasResposta> etiquetas() {
        return ResponseEntity.ok(service.etiquetas());
    }

    @PutMapping("/etiquetas")
    public ResponseEntity<EtiquetasResposta> salvarEtiquetas(@RequestBody EtiquetasRequest request, Authentication a) {
        service.salvarEtiquetas(request, a.getName());
        return ResponseEntity.ok(service.etiquetas());
    }

    @DeleteMapping("/etiquetas")
    public ResponseEntity<EtiquetasResposta> restaurarEtiquetas(Authentication a) {
        service.restaurarEtiquetas(a.getName());
        return ResponseEntity.ok(service.etiquetas());
    }

    @PutMapping(value = "/etiquetas/{id}/imagens/{parametro}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<EtiquetasResposta> enviarImagemEtiqueta(@PathVariable String id, @PathVariable String parametro, @RequestParam("arquivo") MultipartFile arquivo, Authentication a) {
        service.enviarImagemEtiqueta(id, parametro, bytes(arquivo), a.getName());
        return ResponseEntity.ok(service.etiquetas());
    }

    @DeleteMapping("/etiquetas/{id}/imagens/{parametro}")
    public ResponseEntity<EtiquetasResposta> restaurarImagemEtiqueta(@PathVariable String id, @PathVariable String parametro, Authentication a) {
        service.restaurarImagemEtiqueta(id, parametro, a.getName());
        return ResponseEntity.ok(service.etiquetas());
    }

    @GetMapping("/etiquetas/{id}/imagens/{parametro}/conteudo")
    public ResponseEntity<byte[]> conteudoImagemEtiqueta(@PathVariable String id, @PathVariable String parametro) {
        return service.conteudoImagemEtiqueta(id, parametro)
                .map(i -> ResponseEntity.ok().contentType(MediaType.parseMediaType(i.tipo())).cacheControl(CacheControl.noCache()).body(i.conteudo()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/etiquetas/{id}/previa")
    public ResponseEntity<byte[]> previaEtiqueta(@PathVariable String id) {
        return pdf(service.previaEtiqueta(id), "previa-etiqueta.pdf");
    }

    // ---- impressos da consignação ----

    @GetMapping("/impressos")
    public ResponseEntity<ImpressosResposta> impressos() {
        return ResponseEntity.ok(service.impressos());
    }

    @PutMapping("/impressos")
    public ResponseEntity<ImpressosResposta> salvarImpressos(@RequestBody ImpressosRequest request, Authentication a) {
        service.salvarImpressos(request, a.getName());
        return ResponseEntity.ok(service.impressos());
    }

    @DeleteMapping("/impressos")
    public ResponseEntity<ImpressosResposta> restaurarImpressos(Authentication a) {
        service.restaurarImpressos(a.getName());
        return ResponseEntity.ok(service.impressos());
    }

    @PutMapping(value = "/impressos/{tipo}/imagens/{parte}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImpressosResposta> enviarImagemImpresso(@PathVariable String tipo, @PathVariable String parte, @RequestParam("arquivo") MultipartFile arquivo, Authentication a) {
        service.enviarImagemImpresso(tipo, parte, bytes(arquivo), a.getName());
        return ResponseEntity.ok(service.impressos());
    }

    @DeleteMapping("/impressos/{tipo}/imagens/{parte}")
    public ResponseEntity<ImpressosResposta> restaurarImagemImpresso(@PathVariable String tipo, @PathVariable String parte, Authentication a) {
        service.restaurarImagemImpresso(tipo, parte, a.getName());
        return ResponseEntity.ok(service.impressos());
    }

    @GetMapping("/impressos/{tipo}/previa")
    public ResponseEntity<byte[]> previaImpresso(@PathVariable String tipo, @RequestParam(defaultValue = "false") boolean semCliente,
                                                 @RequestParam(required = false) String relatorio, @RequestParam(required = false) String relatorioSemCliente) {
        return pdf(service.previaImpresso(tipo, semCliente, relatorio, relatorioSemCliente), "previa-impresso.pdf");
    }

    private static byte[] bytes(MultipartFile arquivo) {
        try {
            return arquivo.getBytes();
        } catch (IOException e) {
            throw new ItemInvalidoException("Não foi possível ler o arquivo enviado.");
        }
    }

    private static ResponseEntity<byte[]> pdf(byte[] conteudo, String nome) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + nome + "\"").body(conteudo);
    }
}
