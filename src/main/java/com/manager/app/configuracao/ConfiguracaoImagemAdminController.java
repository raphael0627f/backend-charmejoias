package com.manager.app.configuracao;

import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

// envio das imagens da marca pela tela; só quem gerencia a configuração da empresa (o super administrador não tem esta permissão)
@RestController
@RequestMapping("/configuracao-empresa/admin/imagens")
@PreAuthorize("hasAuthority('CONFIGURACAO_EMPRESA_GERENCIAR')")
@RequiredArgsConstructor
public class ConfiguracaoImagemAdminController {

    private final ConfiguracaoImagemService imagens;
    private final ConfiguracaoEmpresaService empresa;

    public record Item(String nome, String rotulo, String origem, String tipo, Integer tamanho, Integer largura, Integer altura,
                       LocalDateTime atualizadoEm, String atualizadoPor, int limiteBytes, String url) {
    }

    @GetMapping
    public ResponseEntity<List<Item>> listar() {
        return ResponseEntity.ok(Arrays.stream(ImagemMarca.values()).map(this::item).toList());
    }

    // multipart, campo "arquivo"; o nome e o Content-Type enviados são ignorados (vale o conteúdo)
    @PutMapping(value = "/{nome}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Item> enviar(@PathVariable String nome, @RequestParam("arquivo") MultipartFile arquivo, Authentication autenticacao) {
        ImagemMarca imagem = achar(nome);
        byte[] bytes;
        try {
            bytes = arquivo.getBytes();
        } catch (IOException e) {
            throw new ItemInvalidoException("Não foi possível ler o arquivo enviado.");
        }
        imagens.salvar(imagem, bytes, autenticacao.getName());
        return ResponseEntity.ok(item(imagem));
    }

    @DeleteMapping("/{nome}")
    public ResponseEntity<Item> restaurar(@PathVariable String nome, Authentication autenticacao) {
        ImagemMarca imagem = achar(nome);
        imagens.restaurar(imagem, autenticacao.getName());
        return ResponseEntity.ok(item(imagem));
    }

    // visualização da imagem em vigor (inclusive a logo dos relatórios, que não tem URL pública)
    @GetMapping("/{nome}/conteudo")
    public ResponseEntity<byte[]> conteudo(@PathVariable String nome) {
        return empresa.imagem(achar(nome))
                .map(i -> ResponseEntity.ok().contentType(MediaType.parseMediaType(i.tipo())).cacheControl(CacheControl.noCache()).body(i.conteudo()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private Item item(ImagemMarca i) {
        int limite = i.grande() ? ImagemValidador.MAX_LOGO_BYTES : ImagemValidador.MAX_ICONE_BYTES;
        String url = "/configuracao-empresa/admin/imagens/" + i.nome() + "/conteudo";
        return imagens.doBanco(i).map(b -> new Item(i.nome(), i.rotulo(), "BANCO", b.tipo(), b.tamanho(), b.largura(), b.altura(), b.atualizadoEm(), b.atualizadoPor(), limite, url))
                .orElseGet(() -> new Item(i.nome(), i.rotulo(), empresa.imagem(i).isPresent() ? "PADRAO" : "NENHUMA", empresa.imagem(i).map(ConfiguracaoEmpresaService.Imagem::tipo).orElse(null),
                        null, null, null, null, null, limite, url));
    }

    private static ImagemMarca achar(String nome) {
        return ImagemMarca.porNome(nome).orElseThrow(() -> new ObjetoNaoEncontradoException("Imagem não encontrada."));
    }
}
