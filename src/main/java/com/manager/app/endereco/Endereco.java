package com.manager.app.endereco;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "enderecos")
@EqualsAndHashCode(of = "id")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Endereco {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String logradouro;
    private String numero;
    private String complemento;
    private String bairro;
    private String municipio;
    private String uf;
    private String cep;
    private String ibge;
    private boolean principal;

    private String pontoReferencia;
    private String descricao;

    // telefone do endereço (opcional): usado somente em endereços de clientes (Planejador de Rotas); nos demais cadastros nunca é gravado
    @Column(length = 20)
    private String telefone;

    @Column(precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(precision = 10, scale = 7)
    private BigDecimal longitude;

    // vazio vira nulo; sem máscara forçada (mesmo tratamento do telefone do cliente), até 20 caracteres
    public void setTelefone(String telefone) {
        this.telefone = telefone == null || telefone.isBlank() ? null : telefone.trim();
    }

    @JsonIgnore
    @CreationTimestamp
    private LocalDateTime createdAt;

    @JsonIgnore
    @UpdateTimestamp
    private LocalDateTime updatedAt;
}
