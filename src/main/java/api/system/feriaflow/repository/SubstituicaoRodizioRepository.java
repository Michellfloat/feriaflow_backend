package api.system.feriaflow.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.SubstituicaoRodizio;
import api.system.feriaflow.model.enums.StatusSubstituicao;

public interface SubstituicaoRodizioRepository extends JpaRepository<SubstituicaoRodizio, Long> {

    @Query("""
            SELECT s FROM SubstituicaoRodizio s
            JOIN FETCH s.setor
            JOIN FETCH s.ferias
            JOIN FETCH s.titular
            JOIN FETCH s.substituto
            JOIN FETCH s.cargoTitular
            JOIN FETCH s.cargoSubstituto
            WHERE s.id = :id
            """)
    Optional<SubstituicaoRodizio> findByIdComDetalhes(@Param("id") Long id);

    @Query("""
            SELECT s FROM SubstituicaoRodizio s
            JOIN FETCH s.setor
            JOIN FETCH s.ferias
            JOIN FETCH s.titular
            JOIN FETCH s.substituto
            JOIN FETCH s.cargoTitular
            JOIN FETCH s.cargoSubstituto
            WHERE s.setor.id = :setorId
            ORDER BY s.dataInicio DESC, s.id DESC
            """)
    List<SubstituicaoRodizio> findBySetorIdComDetalhes(@Param("setorId") Long setorId);

    @Query("""
            SELECT s FROM SubstituicaoRodizio s
            JOIN FETCH s.substituto
            JOIN FETCH s.cargoSubstituto
            WHERE s.ferias.id = :feriasId AND s.status = 'ATIVA'
            """)
    Optional<SubstituicaoRodizio> findAtivaPorFeriasId(@Param("feriasId") Long feriasId);

    boolean existsByFeriasIdAndStatus(Long feriasId, StatusSubstituicao status);

    @Query("""
            SELECT COALESCE(MAX(s.ciclo), 1)
            FROM SubstituicaoRodizio s
            WHERE s.titular.id = :titularId AND s.status <> 'CANCELADA'
            """)
    Integer findCicloAtualPorTitular(@Param("titularId") Long titularId);

    @Query("""
            SELECT DISTINCT s.substituto.id
            FROM SubstituicaoRodizio s
            WHERE s.titular.id = :titularId
              AND s.ciclo = :ciclo
              AND s.status <> 'CANCELADA'
            """)
    List<Long> findSubstitutosQueAssumiramNoCiclo(@Param("titularId") Long titularId, @Param("ciclo") Integer ciclo);

    @Query("""
            SELECT COUNT(s) > 0
            FROM SubstituicaoRodizio s
            WHERE s.substituto.id = :substitutoId
              AND s.status = 'ATIVA'
              AND s.dataInicio <= :fim
              AND s.dataFim >= :inicio
            """)
    boolean existeSubstituicaoAtivaSobreposta(
            @Param("substitutoId") Long substitutoId,
            @Param("inicio") LocalDate inicio,
            @Param("fim") LocalDate fim);
}