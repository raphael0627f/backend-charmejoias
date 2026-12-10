package com.manager.app.financeiro;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ExcedenteAcertoRepository extends JpaRepository<ExcedenteAcerto, Long>, JpaSpecificationExecutor<ExcedenteAcerto> {

    Optional<ExcedenteAcerto> findByAcertoId(Long acertoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ExcedenteAcerto e where e.recebimentoId = :recebimentoId")
    Optional<ExcedenteAcerto> findByRecebimentoIdForUpdate(@Param("recebimentoId") Long recebimentoId);

    java.util.List<ExcedenteAcerto> findByPreAcertoIdOrderByIdAsc(Long preAcertoId);

    // excedentes a destinar (de qualquer origem) por consignação, em lote: [consignacaoId, soma]
    @Query("select e.consignacao.id, sum(e.valor) from ExcedenteAcerto e where e.consignacao.id in :ids "
            + "and e.situacao = com.manager.app.financeiro.ExcedenteAcerto.Situacao.A_DESTINAR group by e.consignacao.id")
    java.util.List<Object[]> somaADestinarPorConsignacao(@Param("ids") java.util.Collection<Long> ids);

    @Query("select e from ExcedenteAcerto e where e.consignacao.id = :consignacaoId and e.origem = com.manager.app.financeiro.ExcedenteAcerto.Origem.PRE_ACERTO order by e.id")
    java.util.List<ExcedenteAcerto> findDoPreAcertoDaConsignacao(@Param("consignacaoId") Long consignacaoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ExcedenteAcerto e where e.contaReceberId = :contaReceberId and e.origem = com.manager.app.financeiro.ExcedenteAcerto.Origem.PRE_ACERTO")
    java.util.List<ExcedenteAcerto> findPreAcertoDoTituloForUpdate(@Param("contaReceberId") Long contaReceberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ExcedenteAcerto e where e.id = :id")
    Optional<ExcedenteAcerto> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ExcedenteAcerto e where e.consignacao.id = :consignacaoId and e.origem = com.manager.app.financeiro.ExcedenteAcerto.Origem.ACERTO")
    Optional<ExcedenteAcerto> findByConsignacaoIdForUpdate(@Param("consignacaoId") Long consignacaoId);
}
