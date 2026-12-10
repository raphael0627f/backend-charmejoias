package com.manager.app.montagem.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

// uma linha do relatório de montagem: uma instrução (ou o aviso de montagem sem instruções); o cabeçalho se repete em todas as linhas da montagem.
// Classe com getters (e não record) porque o JRBeanCollectionDataSource lê as propriedades pelo padrão JavaBeans.
@Getter
@AllArgsConstructor
public class MontagemRelatorioLinhaDTO {
    private final Long montagemId;
    private final String codCliente;
    private final String nomeCliente;
    private final String cidadeCliente;
    private final String dataAcerto;
    private final String mostruario;
    private final String texto;
    private final Boolean concluida;
    private final Boolean comCaixa;
    // true na 1ª linha de uma montagem que recebe o separador pontilhado acima do cabeçalho
    private final Boolean separador;
}
