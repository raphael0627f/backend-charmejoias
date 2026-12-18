package com.manager.app.acertojoia;

import com.manager.app.shared.exception.ItemInvalidoException;
import lombok.RequiredArgsConstructor;

import java.util.List;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class AcertoJoiaValidation {
    // uma consignação só entra em um acerto de joia: recusa quando algum OUTRO acerto (diferente de acertoAtualId,
    // que é nulo na criação) já a inclui
    public void exigirConsignacaoLivre(Long consignacaoId, List<Long> acertosQueAIncluem, Long acertoAtualId){
        acertosQueAIncluem.stream()
                .filter(id -> !id.equals(acertoAtualId))
                .findFirst()
                .ifPresent(outro -> { throw new ItemInvalidoException(
                        "A consignação " + consignacaoId + " já está incluída no acerto de joia " + outro + "."); });
    }

    // a mesma consignação não pode aparecer mais de uma vez na requisição (kits, maletas e acessórios somados)
    public void exigirSemRepeticao(List<Long> consignacoesIds, List<Long> maletasIds, List<Long> acessoriosIds){
        java.util.Set<Long> vistas = new java.util.HashSet<>();
        for (List<Long> lista : List.of(consignacoesIds, maletasIds, acessoriosIds)) {
            for (Long id : lista) {
                if (!vistas.add(id)) {
                    throw new ItemInvalidoException("A consignação " + id + " foi informada mais de uma vez no acerto de joia.");
                }
            }
        }
    }

    public boolean AcertoConsignacaoNova(Long consignacaoId){
        return consignacaoId == null;
    }
}
