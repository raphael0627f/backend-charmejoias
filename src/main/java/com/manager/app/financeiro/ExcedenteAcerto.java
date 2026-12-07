package com.manager.app.financeiro;

import com.manager.app.cliente.Cliente;
import com.manager.app.usuario.Usuario;
import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// excedente do acerto de consignação: valor recebido do cliente acima do valor do acerto. Nasce A_DESTINAR; o destino (crédito ou devolução) é escolhido caso a caso.
@Entity
@Table(name = "excedente_acerto")
@EqualsAndHashCode(of = "id")
@Getter
@Setter
@NoArgsConstructor
public class ExcedenteAcerto {

    public enum Situacao { A_DESTINAR, CREDITO, DEVOLUCAO, CANCELADO }

    public enum Destino { CREDITO, DEVOLUCAO }

    // ACERTO: nasce na confirmação do acerto. PRE_ACERTO: nasce do recebimento manual acima do saldo do título do pré-acerto
    public enum Origem { ACERTO, PRE_ACERTO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "acerto_id")
    private com.manager.app.acertoconsignacao.AcertoConsignacao acerto;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "consignacao_id")
    private com.manager.app.consignacao.Consignacao consignacao;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cliente_id")
    private Cliente cliente;

    private BigDecimal valor;

    @Enumerated(EnumType.STRING)
    private Origem origem = Origem.ACERTO;

    // só no excedente do pré-acerto
    @Column(name = "recebimento_id")
    private Long recebimentoId;

    @Column(name = "pre_acerto_id")
    private Long preAcertoId;

    @Column(name = "conta_receber_id")
    private Long contaReceberId;

    @Enumerated(EnumType.STRING)
    private Situacao situacao = Situacao.A_DESTINAR;

    @Enumerated(EnumType.STRING)
    private Destino destino;

    private LocalDateTime destinadoEm;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destinado_por_id")
    private Usuario destinadoPor;

    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime updatedAt;
}
