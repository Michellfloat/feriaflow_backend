package api.system.feriaflow.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.Setor;
import jakarta.persistence.LockModeType;

public interface SetorRepository extends JpaRepository<Setor, Long> {

    boolean existsByNomeIgnoreCase(String nome);

    Optional<Setor> findByNomeIgnoreCase(String nome);

    boolean existsByNomeIgnoreCaseAndIdNot(String nome, Long id);

    boolean existsByGestorId(Long gestorId);

    boolean existsByIdAndGestorId(Long id, Long gestorId);

    @Query("SELECT s.id FROM Setor s WHERE s.gestor.id = :gestorId")
    List<Long> findIdsByGestorId(@Param("gestorId") Long gestorId);

    @Query("SELECT s FROM Setor s LEFT JOIN FETCH s.gestor ORDER BY s.nome ASC")
    List<Setor> listarComGestor();

    @Query("SELECT s FROM Setor s LEFT JOIN FETCH s.gestor WHERE s.gestor.id = :gestorId ORDER BY s.nome ASC")
    List<Setor> findByGestorIdComGestor(@Param("gestorId") Long gestorId);

    @Query("SELECT s FROM Setor s LEFT JOIN FETCH s.gestor WHERE s.id = :id")
    Optional<Setor> findByIdComGestor(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Setor s WHERE s.id = :id")
    Optional<Setor> findByIdWithLock(@Param("id") Long id);

    java.util.List<api.system.feriaflow.model.Setor> findAllByOrderByNomeAsc();
}
