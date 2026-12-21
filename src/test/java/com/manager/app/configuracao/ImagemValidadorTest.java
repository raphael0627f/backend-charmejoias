package com.manager.app.configuracao;

import com.manager.app.shared.exception.ArquivoMuitoGrandeException;
import com.manager.app.shared.exception.ItemInvalidoException;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// etapa 2H, fatia D: a validação das imagens é pelo conteúdo; todos os arquivos aqui são sintéticos
class ImagemValidadorTest {

    static byte[] imagem(String formato, int largura, int altura) throws Exception {
        BufferedImage img = new BufferedImage(largura, altura, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < largura; x++) for (int y = 0; y < altura; y++) img.setRGB(x, y, (x * 7 + y * 13) & 0xFFFFFF);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(img, formato, o);
        return o.toByteArray();
    }

    static byte[] concat(byte[] a, byte[] b) {
        byte[] r = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    // ICO com uma imagem PNG embutida
    static byte[] ico(int lado) throws Exception {
        byte[] png = imagem("png", lado, lado);
        ByteBuffer b = ByteBuffer.allocate(22 + png.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) 0).putShort((short) 1).putShort((short) 1);
        b.put((byte) lado).put((byte) lado).put((byte) 0).put((byte) 0).putShort((short) 1).putShort((short) 32).putInt(png.length).putInt(22);
        b.put(png);
        return b.array();
    }

    // PNG montado à mão, com CRC válido, para declarar dimensões que não existem de verdade
    static byte[] pngComDimensoes(int largura, int altura) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        byte[] ihdr = ByteBuffer.allocate(13).putInt(largura).putInt(altura).put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0).array();
        chunk(o, "IHDR", ihdr);
        chunk(o, "IEND", new byte[0]);
        return o.toByteArray();
    }

    static void chunk(ByteArrayOutputStream o, String tipo, byte[] dados) {
        o.writeBytes(ByteBuffer.allocate(4).putInt(dados.length).array());
        byte[] td = concat(tipo.getBytes(StandardCharsets.ISO_8859_1), dados);
        o.writeBytes(td);
        CRC32 crc = new CRC32();
        crc.update(td);
        o.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    @Test
    void aceitaPngEJpegValidosComoLogoEIconeEIcoApenasComoIcone() throws Exception {
        var png = ImagemValidador.validar(ImagemMarca.LOGO, imagem("png", 200, 100));
        assertThat(png.tipoMime()).isEqualTo("image/png");
        assertThat(png.largura()).isEqualTo(200);
        assertThat(png.altura()).isEqualTo(100);
        assertThat(ImagemValidador.validar(ImagemMarca.LOGO_RELATORIO, imagem("jpg", 120, 80)).tipoMime()).isEqualTo("image/jpeg");
        assertThat(ImagemValidador.validar(ImagemMarca.ICONE, imagem("png", 64, 64)).tipoMime()).isEqualTo("image/png");
        assertThat(ImagemValidador.validar(ImagemMarca.FAVICON, ico(32)).tipoMime()).isEqualTo("image/x-icon");
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, ico(32))).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("PNG ou JPEG");
    }

    @Test
    void recusaSvgTextoEFormatosNaoPermitidos() throws Exception {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, svg)).isInstanceOf(ItemInvalidoException.class);
        // arquivo de texto "disfarçado" de imagem: o nome ou o tipo informado não importam, só o conteúdo
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, "isto não é imagem".getBytes(StandardCharsets.UTF_8))).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, imagem("gif", 64, 64))).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, imagem("bmp", 64, 64))).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, new byte[0])).isInstanceOf(ItemInvalidoException.class).hasMessageContaining("vazio");
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, null)).isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void recusaPolyglotEMarcasDeScript() throws Exception {
        byte[] png = imagem("png", 64, 64);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, concat(png, "<?php system($_GET['c']); ?>".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(ItemInvalidoException.class);
        // dados quaisquer após o IEND
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, concat(png, new byte[]{1, 2, 3, 4}))).hasMessageContaining("após o fim");
        byte[] jpg = imagem("jpg", 64, 64);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, concat(jpg, new byte[]{1, 2, 3}))).isInstanceOf(ItemInvalidoException.class);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, concat(jpg, "<script>x</script>".getBytes(StandardCharsets.UTF_8)))).isInstanceOf(ItemInvalidoException.class);
        // marca de script dentro de um bloco de texto do próprio PNG
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] base = imagem("png", 64, 64);
        o.writeBytes(Arrays.copyOfRange(base, 0, 33));
        chunk(o, "tEXt", "Comment\0<script>alert(1)</script>".getBytes(StandardCharsets.ISO_8859_1));
        o.writeBytes(Arrays.copyOfRange(base, 33, base.length));
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, o.toByteArray())).hasMessageContaining("conteúdo não permitido");
        // ICO com sobra no fim
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.ICONE, concat(ico(32), new byte[]{9, 9, 9}))).isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void recusaArquivoCorrompidoOuTruncado() throws Exception {
        byte[] png = imagem("png", 64, 64);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, Arrays.copyOf(png, png.length / 2))).isInstanceOf(ItemInvalidoException.class);
        byte[] crcRuim = png.clone();
        crcRuim[crcRuim.length / 2] ^= 0x55;
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, crcRuim)).isInstanceOf(ItemInvalidoException.class);
        byte[] jpg = imagem("jpg", 64, 64);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, Arrays.copyOf(jpg, jpg.length / 2))).isInstanceOf(ItemInvalidoException.class);
        byte[] cabecalhoSo = Arrays.copyOf(png, 20);
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, cabecalhoSo)).isInstanceOf(ItemInvalidoException.class);
        // ICO com diretório apontando para fora do arquivo
        byte[] ico = ico(32);
        ico[18] = (byte) 0xFF;
        ico[19] = (byte) 0xFF;
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.ICONE, ico)).isInstanceOf(ItemInvalidoException.class);
    }

    @Test
    void recusaDimensoesForaDoRazoavelSemDecodificarAImagem() {
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, pngComDimensoes(8, 8))).hasMessageContaining("muito pequena");
        // "bomba de descompressão": dimensões enormes declaradas num arquivo de poucos bytes
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, pngComDimensoes(60000, 60000))).hasMessageContaining("muito grande");
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.ICONE, pngComDimensoes(2000, 2000))).hasMessageContaining("muito grande");
    }

    @Test
    void respeitaOsLimitesDeTamanho() {
        byte[] grande = new byte[2 * 1024 * 1024 + 1];
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO, grande)).isInstanceOf(ArquivoMuitoGrandeException.class).hasMessageContaining("2 MB");
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.LOGO_RELATORIO, grande)).isInstanceOf(ArquivoMuitoGrandeException.class);
        byte[] medio = new byte[512 * 1024 + 1];
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.ICONE, medio)).isInstanceOf(ArquivoMuitoGrandeException.class).hasMessageContaining("512 KB");
        assertThatThrownBy(() -> ImagemValidador.validar(ImagemMarca.FAVICON, medio)).isInstanceOf(ArquivoMuitoGrandeException.class);
    }
}
