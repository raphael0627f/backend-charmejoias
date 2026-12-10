package com.manager.app.planejadorrota.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.manager.app.consignacao.dto.ClienteResumoDTO;
import com.manager.app.endereco.EnderecoDTO;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@JsonPropertyOrder({
        "id",
        "cliente",
        "endereco",
        "ordem",
        "observacao",
        "consignacoesDeixar",
        "consignacoesTrazer",
        "pedidosDeixar",
        "valorAPagar",
        "valorAPagarManual"
})
public class PlanejadorRotaClienteResponseDTO {
    private Long id;
    private ClienteResumoDTO cliente;
    private EnderecoDTO endereco;
    private Integer ordem;
    private String observacao;
    private List<PlanejadorRotaConsignacaoResumoDTO> consignacoesDeixar;
    private List<PlanejadorRotaConsignacaoResumoDTO> consignacoesTrazer;
    private List<PlanejadorRotaPedidoResumoDTO> pedidosDeixar;
    private BigDecimal valorAPagar;
    private boolean valorAPagarManual;
}
