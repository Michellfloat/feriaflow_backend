package api.system.feriaflow.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.Feriado;
import api.system.feriaflow.model.enums.OrigemFeriado;

public interface FeriadoRepository extends JpaRepository<Feriado, Long> {

    boolean existsByDataAndNomeIgnoreCaseAndOrigem(LocalDate data, String nome, OrigemFeriado origem);

    boolean existsByOrigemAndDataBetween(OrigemFeriado origem, LocalDate inicio, LocalDate fim);

    List<Feriado> findByOrigemAndDataBetweenOrderByData(OrigemFeriado origem, LocalDate inicio, LocalDate fim);

    @Query("""
            SELECT f FROM Feriado f
            WHERE f.origem = api.system.feriaflow.model.enums.OrigemFeriado.LOCAL
              AND (f.recorrente = true OR f.data BETWEEN :ini AND :fim)
            """)
    List<Feriado> locaisDoAno(@Param("ini") LocalDate ini, @Param("fim") LocalDate fim);
}