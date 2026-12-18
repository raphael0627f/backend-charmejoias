package com.manager.app.configuracao;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

// configuração da INSTALAÇÃO (nome, marca, módulos, regras, impressos e links), lida de app.* em application.properties / variáveis de
// ambiente. Os valores padrão ficam em application.properties; aqui só há a estrutura. Não confundir com o pacote empresa (cadastro fiscal).
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class ConfiguracaoEmpresaProperties {

    private Empresa empresa = new Empresa();
    private Marca marca = new Marca();
    private Modulos modulos = new Modulos();
    private Regras regras = new Regras();
    private Impressos impressos = new Impressos();
    private List<Link> links = new ArrayList<>();

    @Getter
    @Setter
    public static class Empresa {
        private String nome;
        private String nomeCurto;
        private String segmento;
    }

    @Getter
    @Setter
    public static class Marca {
        private String corPrimaria;
        // variação escura da cor primária, usada em texto e links sobre fundo claro (e-mails)
        private String corPrimariaEscura;
        private String tituloAba;
        private String descricao;
        // imagens como recurso do Spring: classpath:/images/x.png ou file:/caminho/x.png
        private String logo;
        private String icone;
        private String logoRelatorio;
    }

    @Getter
    @Setter
    public static class Modulos {
        private boolean pedidos = true;
        private boolean agenda = true;
        private boolean planejadorRota = true;
        private boolean fluxoCaixa = true;
        private boolean financeiro = true;
        private boolean infinitepay = true;
        private boolean notaFiscal = true;
        private boolean spc = true;
        private boolean montagem = true;
        private boolean mostruario = true;
        private boolean indicadores = true;
        private boolean backup = true;

        public boolean ativo(Modulo modulo) {
            return switch (modulo) {
                case PEDIDOS -> pedidos;
                case AGENDA -> agenda;
                case PLANEJADOR_ROTA -> planejadorRota;
                case FLUXO_CAIXA -> fluxoCaixa;
                case FINANCEIRO -> financeiro;
                case INFINITEPAY -> infinitepay;
                case NOTA_FISCAL -> notaFiscal;
                case SPC -> spc;
                case MONTAGEM -> montagem;
                case MOSTRUARIO -> mostruario;
                case INDICADORES -> indicadores;
                case BACKUP -> backup;
            };
        }
    }

    @Getter
    @Setter
    public static class Regras {
        private String ncmPadrao;
        private String unidadePadrao;
        private boolean referenciaObrigatoriaEmVariavel;
        // consignação e acerto: false = data de entrega, de pré-acerto e de acerto da consignação deixam de ser obrigatórias
        // (o backend sempre as aceitou vazias; quem aplica a obrigatoriedade quando true é o formulário do front)
        private boolean datasConsignacaoObrigatorias;
        // false = o campo data de pré-acerto some do formulário da consignação
        private boolean mostrarDataPreAcertoNaConsignacao;
        // false = o campo/seleção de pré-acerto some do formulário do acerto
        private boolean mostrarPreAcertoNoAcerto;
        // true = o impresso da consignação traz a data de criação (ddMMyy) no rodapé
        private boolean impressoMostraDataCriacao;
    }

    @Getter
    @Setter
    public static class Impressos {
        private List<ImpressoConsignacao> consignacao = new ArrayList<>();
        private Etiqueta etiqueta = new Etiqueta();
    }

    // relatórios (.jasper em /reports/etiqueta/) da etiqueta de produto: impressora de tinta e as demais
    @Getter
    @Setter
    public static class Etiqueta {
        private String tinta;
        private String padrao;
    }

    // um tipo de impresso da consignação: arquivos de cabeçalho e rodapé (na pasta app.storage.relatorio-path) e os relatórios .jasper
    // (em /reports/consignacao/); relatorioSemCliente em branco = usa o mesmo relatório
    @Getter
    @Setter
    public static class ImpressoConsignacao {
        private String tipo;
        private String rotulo;
        private String cabecalho;
        private String rodape;
        private String relatorio;
        private String relatorioSemCliente;

        public String relatorioPara(boolean semCliente) {
            return semCliente && relatorioSemCliente != null && !relatorioSemCliente.isBlank() ? relatorioSemCliente : relatorio;
        }
    }

    @Getter
    @Setter
    public static class Link {
        private String rotulo;
        private String url;
    }

    public ImpressoConsignacao impressoConsignacao(String tipo) {
        return impressos.getConsignacao().stream().filter(i -> i.getTipo() != null && i.getTipo().equalsIgnoreCase(tipo)).findFirst().orElse(null);
    }
}
