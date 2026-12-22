package com.manager.app.configuracao;

import java.util.Arrays;
import java.util.Optional;

// imagens da marca que podem ser enviadas pela tela; o nome é o usado na rota e a chave é a gravada no histórico
public enum ImagemMarca {
    LOGO("logo", "Logo", true),
    ICONE("icone", "Ícone", false),
    FAVICON("favicon", "Favicon (ícone da aba do navegador)", false),
    LOGO_RELATORIO("logo-relatorio", "Logo dos relatórios", true);

    private final String nome;
    private final String rotulo;
    private final boolean grande;

    ImagemMarca(String nome, String rotulo, boolean grande) {
        this.nome = nome;
        this.rotulo = rotulo;
        this.grande = grande;
    }

    public String nome() {
        return nome;
    }

    public String rotulo() {
        return rotulo;
    }

    // logos aceitam até 2 MB; ícone e favicon até 512 KB
    public boolean grande() {
        return grande;
    }

    public String chave() {
        return "imagens." + nome;
    }

    public static Optional<ImagemMarca> porNome(String nome) {
        return Arrays.stream(values()).filter(i -> i.nome.equals(nome)).findFirst();
    }

    public static Optional<ImagemMarca> porChave(String chave) {
        return Arrays.stream(values()).filter(i -> i.chave().equals(chave)).findFirst();
    }
}
