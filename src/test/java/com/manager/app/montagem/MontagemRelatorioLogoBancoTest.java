package com.manager.app.montagem;

import com.manager.app.agenda.AgendaMarcadorRepository;
import com.manager.app.cliente.Cliente;
import com.manager.app.configuracao.ConfiguracaoEmpresaService;
import com.manager.app.configuracao.ConfiguracaoImagemService;
import com.manager.app.configuracao.ConfiguracaoTestes;
import com.manager.app.configuracao.ImagemMarca;
import com.manager.app.endereco.Endereco;
import com.manager.app.mostruario.Mostruario;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// etapa 2H, fatia D: a logo dos relatórios vem do banco quando enviada pela tela e, com a tabela vazia, o PDF sai idêntico ao de antes
class MontagemRelatorioLogoBancoTest {

    private final MontagemMostruarioRepository repository = mock(MontagemMostruarioRepository.class);

    private static MontagemMostruario montagem() {
        Cliente c = new Cliente();
        c.setCodigo("C1");
        c.setNome("Cliente 1");
        Endereco e = new Endereco();
        e.setMunicipio("Cidade 1");
        e.setPrincipal(true);
        c.setEnderecos(new ArrayList<>(List.of(e)));
        Mostruario m = new Mostruario();
        m.setDescricao("Mostruario 1");
        MontagemMostruario mm = new MontagemMostruario();
        mm.setId(1L);
        mm.setCliente(c);
        mm.setMostruario(m);
        mm.setStatus(StatusMontagem.ABERTA);
        MontagemInstrucao ins = new MontagemInstrucao();
        ins.setOrdem(1);
        ins.setTexto("INSTRUCAO 1");
        mm.getInstrucoes().add(ins);
        return mm;
    }

    private MontagemRelatorioService servico(ConfiguracaoImagemService banco) {
        var empresa = new ConfiguracaoEmpresaService(ConfiguracaoTestes.padrao(), new DefaultResourceLoader());
        if (banco != null) empresa.setImagensBanco(banco);
        when(repository.findAllById(any())).thenReturn(List.of(montagem()));
        return new MontagemRelatorioService(repository, mock(AgendaMarcadorRepository.class), empresa);
    }

    // o PDF carrega data de criação e identificador: sem eles a comparação byte a byte é possível
    private static String normalizado(byte[] pdf) {
        return new String(pdf, StandardCharsets.ISO_8859_1).replaceAll("/CreationDate ?\\([^)]*\\)", "").replaceAll("/ID ?\\[[^\\]]*\\]", "");
    }

    private static byte[] pngSintetico() throws Exception {
        BufferedImage img = new BufferedImage(300, 120, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 300; x++) for (int y = 0; y < 120; y++) img.setRGB(x, y, (x * 5 + y * 11) & 0xFFFFFF);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(img, "png", o);
        return o.toByteArray();
    }

    @Test
    void tabelaVaziaGeraOMesmoPdfDeAntesEImagemEnviadaTrocaAlogo() throws Exception {
        byte[] antes = servico(null).gerar(List.of(1L));

        ConfiguracaoImagemService banco = mock(ConfiguracaoImagemService.class);
        when(banco.doBanco(any())).thenReturn(Optional.empty());
        byte[] comTabelaVazia = servico(banco).gerar(List.of(1L));
        assertThat(normalizado(comTabelaVazia)).isEqualTo(normalizado(antes));

        byte[] png = pngSintetico();
        when(banco.doBanco(ImagemMarca.LOGO_RELATORIO)).thenReturn(Optional.of(new ConfiguracaoImagemService.Imagem(png, "image/png", "abc", 300, 120, png.length, LocalDateTime.now(), "x")));
        byte[] comImagem = servico(banco).gerar(List.of(1L));
        assertThat(normalizado(comImagem)).isNotEqualTo(normalizado(antes));
    }
}
