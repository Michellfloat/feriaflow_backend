package api.system.feriaflow.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.SetorCargoQuorum;

public interface SetorCargoQuorumRepository extends JpaRepository<SetorCargoQuorum, Long> {

    @Query("""
            SELECT q FROM SetorCargoQuorum q
            JOIN FETCH q.cargo c
            WHERE q.setor.id = :setorId
            ORDER BY c.nivelHierarquico ASC, c.nome ASC
            """)
    List<SetorCargoQuorum> findBySetorIdComCargo(@Param("setorId") Long setorId);

    @Query("""
            SELECT q FROM SetorCargoQuorum q
            JOIN FETCH q.cargo c
            WHERE q.setor.id = :setorId AND c.id = :cargoId
            """)
    Optional<SetorCargoQuorum> findBySetorIdAndCargoId(@Param("setorId") Long setorId,
            @Param("cargoId") Long cargoId);
}