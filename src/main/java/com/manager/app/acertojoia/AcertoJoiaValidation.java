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

    public boolean AcertoConsignacaoNova(Long consignacaoId){
        return consignacaoId == null;
    }
}
