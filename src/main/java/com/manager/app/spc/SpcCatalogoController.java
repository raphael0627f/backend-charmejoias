package com.manager.app.spc;

import org.springframework.security.access.prepost.PreAuthorize;
import com.manager.app.configuracao.Modulo;
import com.manager.app.configuracao.ModuloAtivo;

import com.manager.app.spc.dto.SpcInsumoOpcionalDTO;
import com.manager.app.spc.dto.SpcProdutoDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@ModuloAtivo(Modulo.SPC)
@RestController
@RequiredArgsConstructor
@RequestMapping(value = "/spc")
public class SpcCatalogoController {

    private final SpcCatalogoService service;

    @GetMapping("/naturezas-inclusao")
    @PreAuthorize(com.manager.app.security.Leitura.SPC)
    public ResponseEntity<List<SpcNaturezaInclusao>> naturezasInclusao(){
        return ResponseEntity.ok(service.naturezasInclusao());
    }

    @GetMapping("/motivos-exclusao")
    @PreAuthorize(com.manager.app.security.Leitura.SPC)
    public ResponseEntity<List<SpcMotivoExclusao>> motivosExclusao(){
        return ResponseEntity.ok(service.motivosExclusao());
    }

    @GetMapping("/produtos")
    @PreAuthorize(com.manager.app.security.Leitura.SPC)
    public ResponseEntity<List<SpcProdutoDTO>> produtos(@RequestParam TipoPessoaSpc tipoPessoa){
        return ResponseEntity.ok(service.produtos(tipoPessoa));
    }

    @GetMapping("/produtos/{codigo}/insumos")
    @PreAuthorize(com.manager.app.security.Leitura.SPC)
    public ResponseEntity<List<SpcInsumoOpcionalDTO>> insumosOpcionais(@PathVariable Integer codigo){
        return ResponseEntity.ok(service.insumosOpcionais(codigo));
    }
}
