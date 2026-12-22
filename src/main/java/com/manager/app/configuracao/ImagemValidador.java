package com.manager.app.configuracao;

import com.manager.app.shared.exception.ArquivoMuitoGrandeException;
import com.manager.app.shared.exception.ItemInvalidoException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Locale;
import java.util.zip.CRC32;

// validação das imagens da marca SEMPRE pelo conteúdo (assinatura e estrutura), nunca pela extensão, pelo nome ou pelo Content-Type enviados.
// Aceita PNG e JPEG (e ICO só para ícone e favicon); não aceita SVG. Recusa arquivo vazio, acima do limite, corrompido, com dados após o fim
// da imagem (polyglot) ou com marcas de script/marcação embutidas, e dimensões fora do razoável.
final class ImagemValidador {

    static final int MAX_LOGO_BYTES = 2 * 1024 * 1024;
    static final int MAX_ICONE_BYTES = 512 * 1024;
    private static final int MAX_LADO_LOGO = 4000;
    private static final int MAX_LADO_ICONE = 1024;
    private static final int MIN_LADO = 16;
    private static final long MAX_PIXELS = 16_000_000L;
    private static final byte[] ASSINATURA_PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final String[] MARCAS_PROIBIDAS = {"<script", "<?php", "<svg", "<html", "<iframe", "javascript:"};

    record Resultado(String tipoMime, int largura, int altura) {
    }

    private ImagemValidador() {
    }

    static Resultado validar(ImagemMarca imagem, byte[] b) {
        return validar(imagem.grande(), b);
    }

    // grande = logos, cabeçalhos e rodapés (2 MB, 4000 px, só PNG/JPEG); pequeno = ícone e favicon (512 KB, 1024 px, aceita ICO)
    static Resultado validar(boolean logo, byte[] b) {
        int maxBytes = logo ? MAX_LOGO_BYTES : MAX_ICONE_BYTES;
        if (b == null || b.length == 0) throw new ItemInvalidoException("O arquivo enviado está vazio.");
        if (b.length > maxBytes) {
            throw new ArquivoMuitoGrandeException("A imagem excede o tamanho máximo de " + (maxBytes / 1024 >= 1024 ? (maxBytes / 1024 / 1024) + " MB" : (maxBytes / 1024) + " KB") + ".");
        }
        semMarcasDeScript(b);
        int maxLado = logo ? MAX_LADO_LOGO : MAX_LADO_ICONE;
        if (ehPng(b)) {
            Resultado r = png(b, maxLado);
            return r;
        }
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return jpeg(b, maxLado);
        }
        if (b.length > 6 && b[0] == 0 && b[1] == 0 && b[2] == 1 && b[3] == 0) {
            if (logo) throw new ItemInvalidoException("Esta imagem aceita apenas arquivos PNG ou JPEG.");
            return ico(b);
        }
        throw new ItemInvalidoException(logo ? "O arquivo enviado não é uma imagem PNG ou JPEG válida."
                : "O arquivo enviado não é uma imagem PNG, JPEG ou ICO válida.");
    }

    private static boolean ehPng(byte[] b) {
        if (b.length < ASSINATURA_PNG.length) return false;
        for (int i = 0; i < ASSINATURA_PNG.length; i++) if (b[i] != ASSINATURA_PNG[i]) return false;
        return true;
    }

    private static void semMarcasDeScript(byte[] b) {
        String texto = new String(b, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        for (String marca : MARCAS_PROIBIDAS) {
            if (texto.contains(marca)) throw new ItemInvalidoException("O arquivo enviado contém conteúdo não permitido em uma imagem.");
        }
    }

    // percorre os blocos do PNG conferindo comprimento e CRC; o último deve ser o IEND e terminar exatamente no fim do arquivo
    private static Resultado png(byte[] b, int maxLado) {
        int pos = 8;
        boolean primeiro = true;
        boolean fim = false;
        int largura = 0;
        int altura = 0;
        while (pos < b.length) {
            if (pos + 12 > b.length) throw corrompido();
            long tamanho = u32(b, pos);
            if (tamanho > b.length - pos - 12L) throw corrompido();
            String tipo = new String(b, pos + 4, 4, StandardCharsets.ISO_8859_1);
            CRC32 crc = new CRC32();
            crc.update(b, pos + 4, (int) tamanho + 4);
            if (crc.getValue() != u32(b, pos + 8 + (int) tamanho)) throw corrompido();
            if (primeiro) {
                if (!tipo.equals("IHDR") || tamanho != 13) throw corrompido();
                largura = (int) u32(b, pos + 8);
                altura = (int) u32(b, pos + 12);
                primeiro = false;
            }
            pos += 12 + (int) tamanho;
            if (tipo.equals("IEND")) {
                fim = true;
                break;
            }
        }
        if (!fim) throw corrompido();
        if (pos != b.length) throw polyglot();
        return decodificar(b, "image/png", largura, altura, maxLado);
    }

    // o JPEG deve terminar com o marcador EOI (FFD9) exatamente no fim do arquivo
    private static Resultado jpeg(byte[] b, int maxLado) {
        if ((b[b.length - 2] & 0xFF) != 0xFF || (b[b.length - 1] & 0xFF) != 0xD9) throw polyglotOuCorrompido();
        return decodificar(b, "image/jpeg", -1, -1, maxLado);
    }

    private static Resultado decodificar(byte[] b, String mime, int larguraPng, int alturaPng, int maxLado) {
        ImageIO.setUseCache(false);
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(b))) {
            Iterator<ImageReader> leitores = ImageIO.getImageReaders(in);
            if (!leitores.hasNext()) throw corrompido();
            ImageReader leitor = leitores.next();
            try {
                leitor.setInput(in, true, true);
                int largura = leitor.getWidth(0);
                int altura = leitor.getHeight(0);
                if (larguraPng > 0 && (largura != larguraPng || altura != alturaPng)) throw corrompido();
                conferirDimensoes(largura, altura, maxLado);
                // decodifica de fato: arquivo cujos dados estão corrompidos falha aqui (as dimensões já foram limitadas antes)
                if (leitor.read(0) == null) throw corrompido();
                return new Resultado(mime, largura, altura);
            } finally {
                leitor.dispose();
            }
        } catch (ItemInvalidoException e) {
            throw e;
        } catch (Exception | OutOfMemoryError e) {
            throw corrompido();
        }
    }

    private static void conferirDimensoes(int largura, int altura, int maxLado) {
        if (largura < MIN_LADO || altura < MIN_LADO) {
            throw new ItemInvalidoException("A imagem é muito pequena: o mínimo é " + MIN_LADO + " x " + MIN_LADO + " pixels.");
        }
        if (largura > maxLado || altura > maxLado || (long) largura * altura > MAX_PIXELS) {
            throw new ItemInvalidoException("A imagem é muito grande: o máximo é " + maxLado + " x " + maxLado + " pixels.");
        }
    }

    // ICO: diretório consistente, cada imagem dentro do arquivo (PNG válido ou bitmap), sem dados sobrando no fim
    private static Resultado ico(byte[] b) {
        int quantidade = (b[4] & 0xFF) | ((b[5] & 0xFF) << 8);
        if (quantidade < 1 || quantidade > 16 || b.length < 6 + quantidade * 16) throw corrompido();
        long fimDosDados = 6L + quantidade * 16L;
        int maiorLado = 0;
        for (int i = 0; i < quantidade; i++) {
            int e = 6 + i * 16;
            int largura = (b[e] & 0xFF) == 0 ? 256 : (b[e] & 0xFF);
            int altura = (b[e + 1] & 0xFF) == 0 ? 256 : (b[e + 1] & 0xFF);
            long tamanho = u32le(b, e + 8);
            long deslocamento = u32le(b, e + 12);
            if (tamanho < 8 || deslocamento < 6L + quantidade * 16L || deslocamento + tamanho > b.length) throw corrompido();
            int ini = (int) deslocamento;
            if (ehPngEm(b, ini)) {
                png(java.util.Arrays.copyOfRange(b, ini, ini + (int) tamanho), 256);
            } else {
                long cabecalho = u32le(b, ini);
                if (cabecalho != 40 && cabecalho != 108 && cabecalho != 124) throw corrompido();
            }
            fimDosDados = Math.max(fimDosDados, deslocamento + tamanho);
            maiorLado = Math.max(maiorLado, Math.max(largura, altura));
        }
        if (fimDosDados != b.length) throw polyglot();
        return new Resultado("image/x-icon", maiorLado, maiorLado);
    }

    private static boolean ehPngEm(byte[] b, int ini) {
        if (ini + ASSINATURA_PNG.length > b.length) return false;
        for (int i = 0; i < ASSINATURA_PNG.length; i++) if (b[ini + i] != ASSINATURA_PNG[i]) return false;
        return true;
    }

    private static long u32(byte[] b, int pos) {
        return ((b[pos] & 0xFFL) << 24) | ((b[pos + 1] & 0xFFL) << 16) | ((b[pos + 2] & 0xFFL) << 8) | (b[pos + 3] & 0xFFL);
    }

    private static long u32le(byte[] b, int pos) {
        if (pos + 4 > b.length) throw corrompido();
        return (b[pos] & 0xFFL) | ((b[pos + 1] & 0xFFL) << 8) | ((b[pos + 2] & 0xFFL) << 16) | ((b[pos + 3] & 0xFFL) << 24);
    }

    private static ItemInvalidoException corrompido() {
        return new ItemInvalidoException("O arquivo enviado está corrompido ou não é uma imagem válida.");
    }

    private static ItemInvalidoException polyglot() {
        return new ItemInvalidoException("O arquivo enviado contém dados após o fim da imagem e foi recusado.");
    }

    private static ItemInvalidoException polyglotOuCorrompido() {
        return new ItemInvalidoException("O arquivo enviado está corrompido ou contém dados após o fim da imagem.");
    }
}
