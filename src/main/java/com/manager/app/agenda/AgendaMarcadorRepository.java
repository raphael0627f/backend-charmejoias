package com.manager.app.agenda;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface AgendaMarcadorRepository extends JpaRepository<AgendaMarcador, Long> {

    long countByRota_Id(Long rotaId);

    List<AgendaMarcador> findByRota_Id(Long rotaId);

    boolean existsByData(LocalDate data);

    boolean existsByDataAndIdNot(LocalDate data, Long id);

    // marcadores de trabalho nas datas informadas (no máximo um por data): usado para sugerir a data do acerto a partir da data de entrega
    @Query("select m from AgendaMarcador m where m.data in :datas and m.tipo = com.manager.app.agenda.AgendaMarcadorTipo.TRABALHA")
    List<AgendaMarcador> findTrabalhaNasDatas(@Param("datas") java.util.Collection<LocalDate> datas);

    @Query("""
            select m from AgendaMarcador m
            left join fetch m.rota
            left join fetch m.createdBy
            left join fetch m.updatedBy
            where (m.data between :inicio and :fim)
               or (m.dataPreAcerto between :inicio and :fim)
               or (m.dataAcerto between :inicio and :fim)
            order by m.data asc
            """)
    List<AgendaMarcador> findByPeriodo(@Param("inicio") LocalDate inicio, @Param("fim") LocalDate fim);
}
