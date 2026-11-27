package api.system.feriaflow.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.Delegacao;
import api.system.feriaflow.model.Usuario;

public interface DelegacaoRepository extends JpaRepository<Delegacao, Long> {

    @Query("""
            SELECT d FROM Delegacao d
            JOIN FETCH d.setor s
            LEFT JOIN FETCH s.gestor
            JOIN FETCH d.gestor
            JOIN FETCH d.substituto
            WHERE d.id = :id
            """)
    Optional<Delegacao> findDetalhadaById(@Param("id") Long id);

    @Query("""
            SELECT d FROM Delegacao d
            JOIN FETCH d.setor s
            LEFT JOIN FETCH s.gestor
            JOIN FETCH d.gestor
            JOIN FETCH d.substituto
            ORDER BY d.dataInicio DESC, d.id DESC
            """)
    List<Delegacao> listarTodas();

    @Query("""
            SELECT d FROM Delegacao d
            JOIN FETCH d.setor s
            LEFT JOIN FETCH s.gestor
            JOIN FETCH d.gestor
            JOIN FETCH d.substituto
            WHERE d.gestor.id = :usuarioId OR d.substituto.id = :usuarioId
            ORDER BY d.dataInicio DESC, d.id DESC
            """)
    List<Delegacao> listarDoUsuario(@Param("usuarioId") Long usuarioId);

    @Query("""
            SELECT COUNT(d) > 0 FROM Delegacao d
            WHERE d.setor.id = :setorId
              AND d.substituto.id = :substitutoId
              AND d.ativa = true
              AND d.setor.gestor.id = d.gestor.id
              AND :data BETWEEN d.dataInicio AND d.dataFim
            """)
    boolean existeVigente(@Param("setorId") Long setorId, @Param("substitutoId") Long substitutoId,
            @Param("data") LocalDate data);

    @Query("""
            SELECT DISTINCT d.setor.id FROM Delegacao d
            WHERE d.substituto.id = :substitutoId
              AND d.ativa = true
              AND d.setor.gestor.id = d.gestor.id
              AND :data BETWEEN d.dataInicio AND d.dataFim
            """)
    List<Long> setorIdsVigentesDoSubstituto(@Param("substitutoId") Long substitutoId, @Param("data") LocalDate data);

    @Query("""
            SELECT d.substituto FROM Delegacao d
            WHERE d.setor.id = :setorId
              AND d.ativa = true
              AND d.setor.gestor.id = d.gestor.id
              AND d.substituto.ativo = true
              AND :data BETWEEN d.dataInicio AND d.dataFim
            """)
    List<Usuario> substitutosVigentes(@Param("setorId") Long setorId, @Param("data") LocalDate data);
}