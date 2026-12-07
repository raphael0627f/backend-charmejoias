package com.manager.app.cliente;

import com.manager.app.consignacao.Consignacao;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Subquery;
import com.manager.app.endereco.Endereco;
import org.springframework.data.jpa.domain.Specification;

// filtro por cidade do cliente: cidade do ENDEREÇO PRINCIPAL, comparada pelo código IBGE (Cidade.ibge = Endereco.ibge). Subconsulta EXISTS: não duplica
// linhas, não precisa de distinct e funciona com paginação/contagem
public final class ClienteCidadeSpecs {

    private ClienteCidadeSpecs() {}

    public static Specification<Cliente> clienteNaCidade(String ibge) {
        return (root, query, cb) -> {
            Subquery<Long> sub = query.subquery(Long.class);
            var cliente = sub.from(Cliente.class);
            Join<Cliente, Endereco> endereco = cliente.join("enderecos");
            sub.select(cb.literal(1L)).where(cb.equal(cliente.get("id"), root.get("id")), cb.isTrue(endereco.get("principal")), cb.equal(endereco.get("ibge"), ibge));
            return cb.exists(sub);
        };
    }

    // consignação cujo cliente está na cidade (consignação sem cliente não entra)
    public static Specification<Consignacao> consignacaoDoClienteNaCidade(String ibge) {
        return (root, query, cb) -> {
            Subquery<Long> sub = query.subquery(Long.class);
            var cliente = sub.from(Cliente.class);
            Join<Cliente, Endereco> endereco = cliente.join("enderecos");
            sub.select(cb.literal(1L)).where(cb.equal(cliente.get("id"), root.get("cliente").get("id")), cb.isTrue(endereco.get("principal")), cb.equal(endereco.get("ibge"), ibge));
            return cb.exists(sub);
        };
    }
}
