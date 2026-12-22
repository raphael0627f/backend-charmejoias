package com.manager.app.configuracao;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.regex.Pattern;

// catálogo FECHADO das chaves de configuração da empresa que podem ser sobrescritas no banco (tabela configuracao_empresa).
// Cada chave sabe o grupo, o tipo, a validação de formato e como aplicar/ler o valor na cópia da configuração.
// Chave fora do catálogo nunca é gravada nem aplicada. Valor do banco vale sobre o do arquivo; sem valor no banco vale o arquivo.
public enum ChaveConfiguracao {

    // módulos
    MODULO_PEDIDOS("modulos.pedidos", Grupo.MODULO, Tipo.BOOLEAN, "Pedidos", null,
            (c, v) -> c.modulos.setPedidos(bool(v)), c -> String.valueOf(c.modulos.isPedidos())),
    MODULO_AGENDA("modulos.agenda", Grupo.MODULO, Tipo.BOOLEAN, "Agenda", null,
            (c, v) -> c.modulos.setAgenda(bool(v)), c -> String.valueOf(c.modulos.isAgenda())),
    MODULO_PLANEJADOR_ROTA("modulos.planejador-rota", Grupo.MODULO, Tipo.BOOLEAN, "Planejador de rota", null,
            (c, v) -> c.modulos.setPlanejadorRota(bool(v)), c -> String.valueOf(c.modulos.isPlanejadorRota())),
    MODULO_FLUXO_CAIXA("modulos.fluxo-caixa", Grupo.MODULO, Tipo.BOOLEAN, "Fluxo de caixa", null,
            (c, v) -> c.modulos.setFluxoCaixa(bool(v)), c -> String.valueOf(c.modulos.isFluxoCaixa())),
    MODULO_FINANCEIRO("modulos.financeiro", Grupo.MODULO, Tipo.BOOLEAN, "Financeiro", null,
            (c, v) -> c.modulos.setFinanceiro(bool(v)), c -> String.valueOf(c.modulos.isFinanceiro())),
    MODULO_INFINITEPAY("modulos.infinitepay", Grupo.MODULO, Tipo.BOOLEAN, "InfinitePay", null,
            (c, v) -> c.modulos.setInfinitepay(bool(v)), c -> String.valueOf(c.modulos.isInfinitepay())),
    MODULO_NOTA_FISCAL("modulos.nota-fiscal", Grupo.MODULO, Tipo.BOOLEAN, "Nota fiscal", null,
            (c, v) -> c.modulos.setNotaFiscal(bool(v)), c -> String.valueOf(c.modulos.isNotaFiscal())),
    MODULO_SPC("modulos.spc", Grupo.MODULO, Tipo.BOOLEAN, "SPC", null,
            (c, v) -> c.modulos.setSpc(bool(v)), c -> String.valueOf(c.modulos.isSpc())),
    MODULO_MONTAGEM("modulos.montagem", Grupo.MODULO, Tipo.BOOLEAN, "Montagem", null,
            (c, v) -> c.modulos.setMontagem(bool(v)), c -> String.valueOf(c.modulos.isMontagem())),
    MODULO_MOSTRUARIO("modulos.mostruario", Grupo.MODULO, Tipo.BOOLEAN, "Mostruário", null,
            (c, v) -> c.modulos.setMostruario(bool(v)), c -> String.valueOf(c.modulos.isMostruario())),
    MODULO_INDICADORES("modulos.indicadores", Grupo.MODULO, Tipo.BOOLEAN, "Indicadores", null,
            (c, v) -> c.modulos.setIndicadores(bool(v)), c -> String.valueOf(c.modulos.isIndicadores())),
    MODULO_BACKUP("modulos.backup", Grupo.MODULO, Tipo.BOOLEAN, "Backup", null,
            (c, v) -> c.modulos.setBackup(bool(v)), c -> String.valueOf(c.modulos.isBackup())),
    MODULO_JOIAS("modulos.joias", Grupo.MODULO, Tipo.BOOLEAN, "Joias (cadastro e acerto de joias)", null,
            (c, v) -> c.modulos.setJoias(bool(v)), c -> String.valueOf(c.modulos.isJoias())),

    // regras
    REGRA_NCM_PADRAO("regras.ncm-padrao", Grupo.REGRA, Tipo.TEXTO, "NCM padrão", "\\d{8}",
            (c, v) -> c.regras.setNcmPadrao(v), c -> c.regras.getNcmPadrao()),
    REGRA_UNIDADE_PADRAO("regras.unidade-padrao", Grupo.REGRA, Tipo.TEXTO, "Unidade padrão", "[A-Za-z]{1,6}",
            (c, v) -> c.regras.setUnidadePadrao(v), c -> c.regras.getUnidadePadrao()),
    REGRA_REFERENCIA_OBRIGATORIA_EM_VARIAVEL("regras.referencia-obrigatoria-em-variavel", Grupo.REGRA, Tipo.BOOLEAN,
            "Referência obrigatória em produto com variação", null,
            (c, v) -> c.regras.setReferenciaObrigatoriaEmVariavel(bool(v)), c -> String.valueOf(c.regras.isReferenciaObrigatoriaEmVariavel())),
    REGRA_DATAS_CONSIGNACAO_OBRIGATORIAS("regras.datas-consignacao-obrigatorias", Grupo.REGRA, Tipo.BOOLEAN,
            "Datas da consignação obrigatórias", null,
            (c, v) -> c.regras.setDatasConsignacaoObrigatorias(bool(v)), c -> String.valueOf(c.regras.isDatasConsignacaoObrigatorias())),
    REGRA_MOSTRAR_DATA_PRE_ACERTO_NA_CONSIGNACAO("regras.mostrar-data-pre-acerto-na-consignacao", Grupo.REGRA, Tipo.BOOLEAN,
            "Mostrar a data de pré-acerto na consignação", null,
            (c, v) -> c.regras.setMostrarDataPreAcertoNaConsignacao(bool(v)), c -> String.valueOf(c.regras.isMostrarDataPreAcertoNaConsignacao())),
    REGRA_MOSTRAR_PRE_ACERTO_NO_ACERTO("regras.mostrar-pre-acerto-no-acerto", Grupo.REGRA, Tipo.BOOLEAN,
            "Mostrar o pré-acerto no acerto", null,
            (c, v) -> c.regras.setMostrarPreAcertoNoAcerto(bool(v)), c -> String.valueOf(c.regras.isMostrarPreAcertoNoAcerto())),
    REGRA_IMPRESSO_MOSTRA_DATA_CRIACAO("regras.impresso-mostra-data-criacao", Grupo.REGRA, Tipo.BOOLEAN,
            "Data de criação no impresso da consignação", null,
            (c, v) -> c.regras.setImpressoMostraDataCriacao(bool(v)), c -> String.valueOf(c.regras.isImpressoMostraDataCriacao())),
    REGRA_ETIQUETA_IMPRIME_REFERENCIA("regras.etiqueta-imprime-referencia", Grupo.REGRA, Tipo.BOOLEAN,
            "Etiqueta imprime a referência no lugar do SKU", null,
            (c, v) -> c.regras.setEtiquetaImprimeReferencia(bool(v)), c -> String.valueOf(c.regras.isEtiquetaImprimeReferencia())),
    REGRA_PERMITIR_PRODUTOS_EXTRAS("regras.permitir-produtos-extras", Grupo.REGRA, Tipo.BOOLEAN,
            "Permitir produtos extras", null,
            (c, v) -> c.regras.setPermitirProdutosExtras(bool(v)), c -> String.valueOf(c.regras.isPermitirProdutosExtras())),

    // marca e empresa (textos e cores; as imagens entram na fatia D)
    MARCA_COR_PRIMARIA("marca.cor-primaria", Grupo.MARCA, Tipo.COR, "Cor primária", null,
            (c, v) -> c.marca.setCorPrimaria(v), c -> c.marca.getCorPrimaria()),
    MARCA_COR_PRIMARIA_ESCURA("marca.cor-primaria-escura", Grupo.MARCA, Tipo.COR, "Cor primária escura", null,
            (c, v) -> c.marca.setCorPrimariaEscura(v), c -> c.marca.getCorPrimariaEscura()),
    MARCA_COR_SECUNDARIA("marca.cor-secundaria", Grupo.MARCA, Tipo.COR, "Cor secundária", null,
            (c, v) -> c.marca.setCorSecundaria(v), c -> c.marca.getCorSecundaria()),
    MARCA_TITULO_ABA("marca.titulo-aba", Grupo.MARCA, Tipo.TEXTO, "Título da aba do navegador", ".{1,80}",
            (c, v) -> c.marca.setTituloAba(v), c -> c.marca.getTituloAba()),
    MARCA_DESCRICAO("marca.descricao", Grupo.MARCA, Tipo.TEXTO, "Descrição do sistema", ".{1,200}",
            (c, v) -> c.marca.setDescricao(v), c -> c.marca.getDescricao()),
    EMPRESA_NOME("empresa.nome", Grupo.MARCA, Tipo.TEXTO, "Nome da empresa", ".{1,100}",
            (c, v) -> c.empresa.setNome(v), c -> c.empresa.getNome()),
    EMPRESA_NOME_CURTO("empresa.nome-curto", Grupo.MARCA, Tipo.TEXTO, "Nome curto da empresa", ".{1,40}",
            (c, v) -> c.empresa.setNomeCurto(v), c -> c.empresa.getNomeCurto());

    public enum Grupo { MODULO, REGRA, MARCA }

    public enum Tipo { BOOLEAN, TEXTO, COR }

    private static final Pattern COR = Pattern.compile("#[0-9a-fA-F]{6}");

    private final String chave;
    private final Grupo grupo;
    private final Tipo tipo;
    private final String rotulo;
    private final Pattern formato;
    private final BiConsumer<ConfiguracaoEmpresaResolver.Copia, String> aplicador;
    private final Function<ConfiguracaoEmpresaResolver.Copia, String> leitor;

    ChaveConfiguracao(String chave, Grupo grupo, Tipo tipo, String rotulo, String formato,
                      BiConsumer<ConfiguracaoEmpresaResolver.Copia, String> aplicador,
                      Function<ConfiguracaoEmpresaResolver.Copia, String> leitor) {
        this.chave = chave;
        this.grupo = grupo;
        this.tipo = tipo;
        this.rotulo = rotulo;
        this.formato = formato == null ? null : Pattern.compile(formato);
        this.aplicador = aplicador;
        this.leitor = leitor;
    }

    public String chave() { return chave; }
    public Grupo grupo() { return grupo; }
    public Tipo tipo() { return tipo; }
    public String rotulo() { return rotulo; }

    public static Optional<ChaveConfiguracao> porChave(String chave) {
        return Arrays.stream(values()).filter(c -> c.chave.equals(chave)).findFirst();
    }

    // true quando o valor tem o formato esperado para a chave (regras de negócio, como contraste, ficam na fatia B)
    public boolean valido(String valor) {
        if (valor == null) return false;
        return switch (tipo) {
            case BOOLEAN -> valor.equals("true") || valor.equals("false");
            case COR -> COR.matcher(valor).matches();
            case TEXTO -> (formato == null ? !valor.isBlank() : formato.matcher(valor).matches()) && !(grupo == Grupo.MARCA && temSinalDeMarcacao(valor));
        };
    }

    // textos da marca saem na tela, nos e-mails e nos impressos: sem HTML
    private static boolean temSinalDeMarcacao(String valor) {
        return valor.indexOf('<') >= 0 || valor.indexOf('>') >= 0;
    }

    // mensagem formal para valor fora do formato
    public String mensagemInvalido() {
        return switch (tipo) {
            case BOOLEAN -> "O valor de \"" + rotulo + "\" deve ser verdadeiro ou falso.";
            case COR -> "A cor informada para \"" + rotulo + "\" deve estar no formato #rrggbb.";
            case TEXTO -> this == REGRA_NCM_PADRAO ? "O NCM padrão deve ter exatamente 8 dígitos."
                    : this == REGRA_UNIDADE_PADRAO ? "A unidade padrão deve ter de 1 a 6 letras."
                    : "O valor de \"" + rotulo + "\" deve ser informado, respeitar o tamanho máximo permitido"
                    + (grupo == Grupo.MARCA ? " e não conter os caracteres < ou >." : ".");
        };
    }

    // permissão exigida para alterar a chave: módulos e regras = sistema; marca e empresa = configuração da empresa
    public com.manager.app.usuario.Permissao permissaoExigida() {
        return grupo == Grupo.MARCA ? com.manager.app.usuario.Permissao.CONFIGURACAO_EMPRESA_GERENCIAR
                : com.manager.app.usuario.Permissao.CONFIGURACAO_SISTEMA_GERENCIAR;
    }

    void aplicar(ConfiguracaoEmpresaResolver.Copia copia, String valor) {
        aplicador.accept(copia, valor);
    }

    String ler(ConfiguracaoEmpresaResolver.Copia copia) {
        return leitor.apply(copia);
    }

    private static boolean bool(String valor) {
        return Boolean.parseBoolean(valor);
    }
}
