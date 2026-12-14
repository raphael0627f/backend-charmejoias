package com.manager.app.financeiro;

import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.usuario.Usuario;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// cálculos e regras do recebimento e do estorno de recebimento sem acesso a banco de dados (testáveis em JUnit puro).
// valorTotal = principal + juros + multa - desconto (ENTRA no banco); somente o PRINCIPAL abate o título.
public final class RecebimentoCalculo {

    private RecebimentoCalculo() {}

    // excedente: parte do valor informado acima do saldo (só título de pré-acerto com aceite); zero nos demais casos
    public record ResultadoRecebimento(ContaReceberRecebimento recebimento, MovimentacaoBanco movimentacao, BigDecimal excedente) {
        public ResultadoRecebimento(ContaReceberRecebimento recebimento, MovimentacaoBanco movimentacao) {
            this(recebimento, movimentacao, BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA));
        }
    }

    public static BigDecimal valorTotal(BigDecimal principal, BigDecimal juros, BigDecimal multa, BigDecimal desconto) {
        return PagamentoCalculo.valorTotal(principal, juros, multa, desconto);
    }

    // título apto a receber: ABERTO ou RECEBIDO_PARCIAL
    public static void validarTitulo(ContaReceber titulo) {
        if (titulo.getSituacao() == SituacaoContaReceber.CANCELADO) {
            throw new ItemInvalidoException("O título cancelado não admite recebimento.");
        }
        if (titulo.getSituacao() == SituacaoContaReceber.RECEBIDO) {
            throw new ItemInvalidoException("O título já está integralmente recebido.");
        }
    }

    // valida e aplica o recebimento: atualiza valor recebido e situação do título e devolve o recebimento e a movimentação de ENTRADA (ainda não gravados)
    public static ResultadoRecebimento receber(ContaReceber titulo, Banco banco, FormaPagamento forma, LocalDate dataRecebimento, BigDecimal principal,
                                               BigDecimal juros, BigDecimal multa, BigDecimal desconto, String observacao, Usuario usuario, LocalDate hoje) {
        return receber(titulo, banco, forma, dataRecebimento, principal, juros, multa, desconto, observacao, usuario, hoje, false, null);
    }

    // permiteExcedente (recebimento manual de título de pré-acerto): o principal informado pode superar o saldo em aberto; o principal que abate o título fica
    // limitado ao saldo e a diferença é o excedente (entra no banco junto: valorTotal = principalAbatido + excedente + juros + multa - desconto). Exige o aceite
    // explícito do usuário (aceitaExcedente = true); sem ele nada é gravado e a resposta é 409 com a pergunta.
    public static ResultadoRecebimento receber(ContaReceber titulo, Banco banco, FormaPagamento forma, LocalDate dataRecebimento, BigDecimal principal,
                                               BigDecimal juros, BigDecimal multa, BigDecimal desconto, String observacao, Usuario usuario, LocalDate hoje,
                                               boolean permiteExcedente, Boolean aceitaExcedente) {
        validarTitulo(titulo);
        BigDecimal p = CalculoFinanceiro.validarValorPositivo(principal);
        BigDecimal j = PagamentoCalculo.opcional(juros, "juros");
        BigDecimal m = PagamentoCalculo.opcional(multa, "multa");
        BigDecimal d = PagamentoCalculo.opcional(desconto, "desconto");
        CalculoFinanceiro.validarDataNaoFutura(dataRecebimento, hoje);
        if (banco == null) throw new ItemInvalidoException("Informe o banco.");
        if (forma == null) throw new ItemInvalidoException("Informe a forma de pagamento.");
        CalculoFinanceiro.validarBancoAtivo(banco);
        if (!forma.isAtivo()) throw new ItemInvalidoException("A forma de pagamento \"" + forma.getNome() + "\" está desativada.");

        BigDecimal aberto = ContaReceberCalculo.valorAberto(titulo.getSituacao(), titulo.getValor(), titulo.getValorRecebido());
        BigDecimal excedente = BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA);
        BigDecimal principalInformado = p;
        if (p.compareTo(aberto) > 0) {
            if (!permiteExcedente) {
                throw new ItemInvalidoException("O valor principal não pode ser superior ao valor em aberto (" + MovimentacaoBancoService.moeda(aberto) + ").");
            }
            excedente = p.subtract(aberto);
            if (!Boolean.TRUE.equals(aceitaExcedente)) {
                throw new com.manager.app.shared.exception.ObjetoEmUsoException("O valor informado supera o saldo em aberto em " + MovimentacaoBancoService.moeda(excedente)
                        + "; a diferença de " + MovimentacaoBancoService.moeda(excedente) + " será registrada como excedente a destinar (crédito ou devolução). Confirme para prosseguir.");
            }
            p = aberto;
        }
        if (d.compareTo(p.add(j).add(m)) > 0) {
            throw new ItemInvalidoException("O desconto não pode ser superior à soma do valor principal, dos juros e da multa.");
        }
        BigDecimal total = valorTotal(principalInformado, j, m, d);
        if (total.signum() <= 0) throw new ItemInvalidoException("O valor total do recebimento deve ser maior que zero.");

        ContaReceberRecebimento r = new ContaReceberRecebimento();
        r.setContaReceber(titulo);
        r.setDataRecebimento(dataRecebimento);
        r.setValorPrincipal(p);
        r.setJuros(j);
        r.setMulta(m);
        r.setDesconto(d);
        r.setValorTotal(total);
        r.setValorExcedente(excedente);
        r.setBanco(banco);
        r.setFormaPagamento(forma);
        r.setObservacao(observacao == null || observacao.isBlank() ? null : observacao.trim());

        titulo.setValorRecebido(CalculoFinanceiro.arredondar(titulo.getValorRecebido()).add(p));
        titulo.setSituacao(ContaReceberCalculo.situacaoPara(titulo.getValor(), titulo.getValorRecebido()));

        MovimentacaoBanco entrada = CalculoFinanceiro.movimentacao(banco, dataRecebimento, TipoMovimentacao.ENTRADA, total,
                OrigemMovimentacao.RECEBIMENTO_CONTA_RECEBER,
                "Recebimento do título nº " + titulo.getNumero() + " - " + titulo.getDescricao() + " - " + ContaReceberMapper.pagadorExibicao(titulo)
                        + (excedente.signum() > 0 ? " (inclui excedente de " + MovimentacaoBancoService.moeda(excedente) + ")" : ""), usuario);
        entrada.setContaReceberId(titulo.getId());
        return new ResultadoRecebimento(r, entrada, excedente);
    }

    // desconto total: o desconto cobre principal + juros + multa (valor total zero). Não há flag: o backend infere pelos valores informados
    public static boolean descontoTotal(BigDecimal principal, BigDecimal juros, BigDecimal multa, BigDecimal desconto) {
        return principal != null && principal.signum() > 0 && desconto != null && desconto.signum() > 0
                && valorTotal(principal, juros, multa, desconto).signum() == 0;
    }

    // quitação com desconto total (origem DESCONTO): só o saldo INTEIRO em aberto, com motivo; sem banco, sem forma e sem movimentação bancária.
    // O principal abate o título normalmente (RECEBIDO); o desconto fica registrado no próprio recebimento.
    public static ContaReceberRecebimento quitarComDescontoTotal(ContaReceber titulo, LocalDate dataRecebimento, BigDecimal principal, BigDecimal juros,
                                                                 BigDecimal multa, BigDecimal desconto, String observacao, LocalDate hoje) {
        validarTitulo(titulo);
        BigDecimal p = CalculoFinanceiro.validarValorPositivo(principal);
        BigDecimal j = PagamentoCalculo.opcional(juros, "juros");
        BigDecimal m = PagamentoCalculo.opcional(multa, "multa");
        BigDecimal d = PagamentoCalculo.opcional(desconto, "desconto");
        CalculoFinanceiro.validarDataNaoFutura(dataRecebimento, hoje);
        String motivo = PagamentoCalculo.motivoDescontoTotal(observacao);
        BigDecimal aberto = ContaReceberCalculo.valorAberto(titulo.getSituacao(), titulo.getValor(), titulo.getValorRecebido());
        if (p.compareTo(aberto) != 0) {
            throw new ItemInvalidoException(PagamentoCalculo.msgPrincipalDescontoTotal(aberto));
        }
        if (d.compareTo(p.add(j).add(m)) != 0) throw new ItemInvalidoException("O desconto total deve cobrir o valor principal, os juros e a multa.");

        ContaReceberRecebimento r = new ContaReceberRecebimento();
        r.setContaReceber(titulo);
        r.setOrigem(ContaReceberRecebimento.Origem.DESCONTO);
        r.setDataRecebimento(dataRecebimento);
        r.setValorPrincipal(p);
        r.setJuros(j);
        r.setMulta(m);
        r.setDesconto(d);
        r.setValorTotal(BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA));
        r.setValorExcedente(BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA));
        r.setObservacao(motivo);
        titulo.setValorRecebido(CalculoFinanceiro.arredondar(titulo.getValorRecebido()).add(p));
        titulo.setSituacao(ContaReceberCalculo.situacaoPara(titulo.getValor(), titulo.getValorRecebido()));
        return r;
    }

    // saldo integral em aberto (recebimento em lote); zero = nada a receber
    public static BigDecimal saldoIntegral(ContaReceber titulo) {
        validarTitulo(titulo);
        BigDecimal aberto = ContaReceberCalculo.valorAberto(titulo.getSituacao(), titulo.getValor(), titulo.getValorRecebido());
        if (aberto.signum() <= 0) throw new ItemInvalidoException("O título não possui valor em aberto.");
        return aberto;
    }

    // estorno de aplicação de crédito (sem banco e sem movimentação): marca o recebimento e reabre o saldo do título; a devolução ao lote é feita por quem chama
    public static void estornarSemBanco(ContaReceberRecebimento recebimento, String motivo, Usuario usuario, LocalDateTime agora) {
        if (recebimento.isEstornada()) throw new ItemInvalidoException("Este recebimento já foi estornado.");
        ContaReceber titulo = recebimento.getContaReceber();
        recebimento.setEstornada(true);
        recebimento.setEstornoMotivo(motivo);
        recebimento.setEstornadaEm(agora);
        recebimento.setEstornadaPor(usuario);
        BigDecimal recebido = CalculoFinanceiro.arredondar(titulo.getValorRecebido()).subtract(CalculoFinanceiro.arredondar(recebimento.getValorPrincipal()));
        titulo.setValorRecebido(recebido.signum() < 0 ? BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA) : recebido);
        titulo.setSituacao(ContaReceberCalculo.situacaoPara(titulo.getValor(), titulo.getValorRecebido()));
    }

    // estorno: marca o recebimento e a movimentação original, reduz o valor recebido pelo principal e devolve a movimentação inversa (SAÍDA).
    // Permitido com banco desativado e mesmo que o saldo do banco fique negativo (a resposta traz o aviso).
    public static MovimentacaoBanco estornar(ContaReceberRecebimento recebimento, MovimentacaoBanco original, String motivo, Usuario usuario,
                                             LocalDate hoje, LocalDateTime agora) {
        if (recebimento.isEstornada()) throw new ItemInvalidoException("Este recebimento já foi estornado.");
        ContaReceber titulo = recebimento.getContaReceber();
        recebimento.setEstornada(true);
        recebimento.setEstornoMotivo(motivo);
        recebimento.setEstornadaEm(agora);
        recebimento.setEstornadaPor(usuario);

        BigDecimal recebido = CalculoFinanceiro.arredondar(titulo.getValorRecebido()).subtract(CalculoFinanceiro.arredondar(recebimento.getValorPrincipal()));
        titulo.setValorRecebido(recebido.signum() < 0 ? BigDecimal.ZERO.setScale(CalculoFinanceiro.ESCALA) : recebido);
        titulo.setSituacao(ContaReceberCalculo.situacaoPara(titulo.getValor(), titulo.getValorRecebido()));

        original.setEstornada(true);
        original.setMotivoEstorno(motivo);
        original.setEstornadaEm(agora);
        original.setEstornadaPor(usuario);
        MovimentacaoBanco inversa = CalculoFinanceiro.movimentacao(original.getBanco(), hoje, TipoMovimentacao.SAIDA, original.getValor(),
                OrigemMovimentacao.ESTORNO_RECEBIMENTO, "Estorno do recebimento do título nº " + titulo.getNumero() + " - " + titulo.getDescricao() + ": " + motivo, usuario);
        inversa.setEstornoDe(original);
        inversa.setContaReceberId(titulo.getId());
        inversa.setRecebimentoId(recebimento.getId());
        return inversa;
    }
}
