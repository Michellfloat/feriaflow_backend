package api.system.feriaflow.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.enums.StatusFerias;

public interface SolicitacaoFeriasRepository extends JpaRepository<SolicitacaoFerias, Long> {

    boolean existsBySetorId(Long setorId);

    boolean existsByIdAndUsuarioId(Long id, Long usuarioId);

    @Query("SELECT f.setor.id FROM SolicitacaoFerias f WHERE f.id = :id")
    Optional<Long> findSetorIdById(@Param("id") Long id);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario u
            LEFT JOIN FETCH u.cargo
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.id = :id
            """)
    Optional<SolicitacaoFerias> findDetalhadaById(@Param("id") Long id);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario u
            LEFT JOIN FETCH u.cargo
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.usuario.id = :usuarioId
            ORDER BY f.dataInicio DESC, f.id DESC
            """)
    List<SolicitacaoFerias> findDoUsuario(@Param("usuarioId") Long usuarioId);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario u
            LEFT JOIN FETCH u.cargo
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.usuario.id = :usuarioId
              AND f.status = :status
            ORDER BY f.dataInicio DESC, f.id DESC
            """)
    List<SolicitacaoFerias> findDoUsuarioPorStatus(@Param("usuarioId") Long usuarioId,
            @Param("status") StatusFerias status);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario u
            LEFT JOIN FETCH u.cargo
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.setor.id IN :setorIds
              AND f.status = api.system.feriaflow.model.enums.StatusFerias.PENDENTE
            ORDER BY f.dataInicio ASC, f.id ASC
            """)
    List<SolicitacaoFerias> findPendentesDosSetores(@Param("setorIds") Collection<Long> setorIds);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario u
            LEFT JOIN FETCH u.cargo
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.status = api.system.feriaflow.model.enums.StatusFerias.PENDENTE
            ORDER BY f.dataInicio ASC, f.id ASC
            """)
    List<SolicitacaoFerias> findTodasPendentes();

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario u
            LEFT JOIN FETCH u.cargo
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.setor.id = :setorId
              AND f.status IN :status
              AND f.dataInicio <= :fim
              AND f.dataFim >= :inicio
            ORDER BY f.dataInicio ASC, f.id ASC
            """)
    List<SolicitacaoFerias> buscarPorSetorEPeriodo(@Param("setorId") Long setorId,
            @Param("status") Collection<StatusFerias> status, @Param("inicio") LocalDate inicio,
            @Param("fim") LocalDate fim);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario u
            JOIN FETCH u.cargo c
            WHERE f.setor.id = :setorId
              AND f.status = api.system.feriaflow.model.enums.StatusFerias.APROVADA
              AND c.id = :cargoId
              AND f.dataInicio <= :fim
              AND f.dataFim >= :inicio
            ORDER BY f.dataInicio ASC, f.id ASC
            """)
    List<SolicitacaoFerias> buscarAprovadasPorSetorCargoEPeriodo(
            @Param("setorId") Long setorId,
            @Param("cargoId") Long cargoId,
            @Param("inicio") LocalDate inicio,
            @Param("fim") LocalDate fim);

    @Query("""
            SELECT COUNT(f) > 0 FROM SolicitacaoFerias f
            WHERE f.usuario.id = :usuarioId
              AND f.status IN :status
              AND f.dataInicio <= :fim
              AND f.dataFim >= :inicio
            """)
    boolean existeSobreposicaoDoUsuario(@Param("usuarioId") Long usuarioId,
            @Param("status") Collection<StatusFerias> status, @Param("inicio") LocalDate inicio,
            @Param("fim") LocalDate fim);

    @Query("""
            SELECT COUNT(f) > 0 FROM SolicitacaoFerias f
            WHERE f.usuario.id = :usuarioId
              AND f.status IN :status
              AND f.dataFim >= :data
            """)
    boolean existeAtivaAPartirDe(@Param("usuarioId") Long usuarioId,
            @Param("status") Collection<StatusFerias> status, @Param("data") LocalDate data);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.usuario.id = :usuarioId
              AND f.status = api.system.feriaflow.model.enums.StatusFerias.APROVADA
            ORDER BY f.dataInicio ASC, f.id ASC
            """)
    List<SolicitacaoFerias> aprovadasDoUsuario(@Param("usuarioId") Long usuarioId);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.setor.id = :setorId
              AND f.status = api.system.feriaflow.model.enums.StatusFerias.APROVADA
              AND f.dataInicio <= :fim
              AND f.dataFim >= :inicio
            ORDER BY f.dataInicio ASC, f.usuario.nome ASC
            """)
    List<SolicitacaoFerias> aprovadasDoSetorNoPeriodo(@Param("setorId") Long setorId,
            @Param("inicio") LocalDate inicio, @Param("fim") LocalDate fim);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario
            JOIN FETCH f.setor
            LEFT JOIN FETCH f.decididoPor
            WHERE f.status = api.system.feriaflow.model.enums.StatusFerias.APROVADA
              AND f.dataInicio <= :fim
              AND f.dataFim >= :inicio
            ORDER BY f.setor.nome ASC, f.dataInicio ASC, f.usuario.nome ASC
            """)
    List<SolicitacaoFerias> aprovadasNoPeriodo(@Param("inicio") LocalDate inicio, @Param("fim") LocalDate fim);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            WHERE f.usuario.id = :usuarioId
              AND f.status IN :status
              AND f.periodoAquisitivoInicio IS NOT NULL
            ORDER BY f.dataInicio ASC, f.id ASC
            """)
    List<SolicitacaoFerias> findAtivasComPeriodo(@Param("usuarioId") Long usuarioId,
            @Param("status") Collection<StatusFerias> status);

    @Query("""
            SELECT f FROM SolicitacaoFerias f
            JOIN FETCH f.usuario u
            LEFT JOIN FETCH u.cargo
            JOIN FETCH f.setor
            WHERE f.setor.id = :setorId
              AND f.status = api.system.feriaflow.model.enums.StatusFerias.APROVADA
              AND f.dataFim >= :data
            ORDER BY f.dataInicio ASC, f.id ASC
            """)
    List<SolicitacaoFerias> findAprovadasDoSetorAPartirDe(@Param("setorId") Long setorId,
            @Param("data") LocalDate data);
}