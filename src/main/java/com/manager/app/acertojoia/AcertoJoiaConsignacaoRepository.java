package com.manager.app.acertojoia;


import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AcertoJoiaConsignacaoRepository extends JpaRepository<AcertoJoiaConsignacao, Long> {

    // ids dos acertos de joia que já incluem a consignação
    @Query("select ac.acertoJoia.id from AcertoJoiaConsignacao ac where ac.consignacao.id = :consignacaoId order by ac.acertoJoia.id")
    List<Long> acertosDaConsignacao(@Param("consignacaoId") Long consignacaoId);
}
