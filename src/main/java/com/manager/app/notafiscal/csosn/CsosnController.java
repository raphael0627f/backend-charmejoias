package com.manager.app.notafiscal.csosn;

import org.springframework.security.access.prepost.PreAuthorize;
import com.manager.app.configuracao.Modulo;
import com.manager.app.configuracao.ModuloAtivo;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@ModuloAtivo(Modulo.NOTA_FISCAL)
@RestController
@RequiredArgsConstructor
@RequestMapping(value = "/csosn")
public class CsosnController {

    private final CsosnService service;

    @GetMapping
    @PreAuthorize(com.manager.app.security.Leitura.TABELAS_FISCAIS)
    public ResponseEntity<List<Csosn>> findAll(){
        return ResponseEntity.ok(service.findAll());
    }
}
