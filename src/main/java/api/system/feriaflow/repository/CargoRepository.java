package api.system.feriaflow.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import api.system.feriaflow.model.Cargo;

public interface CargoRepository extends JpaRepository<Cargo, Long> {

    List<Cargo> findAllByOrderByNivelHierarquicoAscNomeAsc();

    List<Cargo> findByAtivoTrueOrderByNivelHierarquicoAscNomeAsc();

    Optional<Cargo> findBySiglaIgnoreCase(String sigla);

    boolean existsByNomeIgnoreCase(String nome);

    boolean existsBySiglaIgnoreCase(String sigla);

    boolean existsByNomeIgnoreCaseAndIdNot(String nome, Long id);

    boolean existsBySiglaIgnoreCaseAndIdNot(String sigla, Long id);
}