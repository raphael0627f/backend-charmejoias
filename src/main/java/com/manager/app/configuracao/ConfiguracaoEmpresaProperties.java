package com.manager.app.configuracao;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

// configuração da INSTALAÇÃO (nome, marca, módulos, regras, e impressos), lida de app.* em application.properties / variáveis de
// ambiente. Os valores padrão ficam em application.properties; aqui só há a estrutura. Não confundir com o pacote empresa (cadastro fiscal).
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class ConfiguracaoEmpresaProperties {

    private Empresa empresa = new Empresa();
    private Marca marca = new Marca();
    private Modulos modulos = new Modulos();
    private Regras regras = new Regras();
    private Etiquetas etiquetas = new Etiquetas();
    private Impressos impressos = new Impressos();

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
        // cor secundária opcional (ex.: marrom da identidade); vazia = a empresa não define e o front mantém o visual padrão
        private String corSecundaria;
        private String tituloAba;
        private String descricao;
        // imagens como recurso do Spring: classpath:/images/x.png ou file:/caminho/x.png
        private String logo;
        private String icone;
        // ícone da aba do navegador; vazio = usa o ícone da marca
        private String favicon;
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
        // Acerto Joias: desligado por padrão, ligado por configuração
        private boolean joias = false;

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
                case JOIAS -> joias;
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
        // true = a etiqueta de produto (sem variação) imprime a referência do produto no lugar do SKU
        private boolean etiquetaImprimeReferencia;
        // true = a consignação, o pré-acerto e o acerto aceitam produtos extras (itens fora da lista normal, marcados "Extra")
        private boolean permitirProdutosExtras;
    }

    @Getter
    @Setter
    public static class Impressos {
        private List<ImpressoConsignacao> consignacao = new ArrayList<>();
        private ImpressoAcertoJoia acertoJoia = new ImpressoAcertoJoia();
    }

    // páginas de consignação do acerto de joias (relatórios em /reports/acertojoia/). Em branco = relAcerto, sem imagens. tipoImagens = o
    // tipo de impresso da consignação cujo cabeçalho e rodapé são enviados ao relatório
    @Getter
    @Setter
    public static class ImpressoAcertoJoia {
        private String relatorio;
        private String relatorioSemCliente;
        private String tipoImagens;
    }

    // modelos de etiqueta de produto da instalação (app.etiquetas.*)
    @Getter
    @Setter
    public static class Etiquetas {
        // id do modelo selecionado ao abrir a tela
        private String modeloPadrao;
        // modelos aceitos pelo legado "impressora" da requisição: TINTA usa modeloLegadoTinta; as demais usam modeloLegadoPadrao
        private String modeloLegadoTinta;
        private String modeloLegadoPadrao;
        private List<ModeloEtiqueta> modelos = new ArrayList<>();
    }

    // um modelo: relatório (.jasper em /reports/etiqueta/), se imprime o tamanho e as imagens (nomes em /images/) enviadas como parâmetros
    // LOGO, RODAPE e INSTAGRAM (em branco = parâmetro não enviado)
    @Getter
    @Setter
    public static class ModeloEtiqueta {
        private String id;
        private String rotulo;
        private String relatorio;
        private boolean usaTamanho;
        private String logo;
        private String rodape;
        private String instagram;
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

    public ImpressoConsignacao impressoConsignacao(String tipo) {
        return getImpressos().getConsignacao().stream().filter(i -> i.getTipo() != null && i.getTipo().equalsIgnoreCase(tipo)).findFirst().orElse(null);
    }
}
