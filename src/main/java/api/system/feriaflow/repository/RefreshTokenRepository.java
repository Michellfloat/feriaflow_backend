package api.system.feriaflow.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.RefreshToken;
import jakarta.persistence.LockModeType;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /** Lock na linha: duas renovaÃ§Ãµes simultÃ¢neas com o mesmo token sÃ£o serializadas (a 2Âª vÃª o token jÃ¡ usado). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :hash")
    Optional<RefreshToken> findByTokenHashComLock(@Param("hash") String hash);

    Optional<RefreshToken> findByTokenHash(String hash);

    @Modifying
    @Query("update RefreshToken t set t.revogadoEm = :agora where t.familiaId = :familia and t.revogadoEm is null")
    int revogarFamilia(@Param("familia") String familia, @Param("agora") LocalDateTime agora);

    @Modifying
    @Query("update RefreshToken t set t.revogadoEm = :agora where t.usuarioId = :usuarioId and t.revogadoEm is null")
    int revogarTodosDoUsuario(@Param("usuarioId") Long usuarioId, @Param("agora") LocalDateTime agora);

    @Modifying
    @Query("""
            update RefreshToken t set t.revogadoEm = :agora
            where t.usuarioId = :usuarioId and t.familiaId <> :familia and t.revogadoEm is null
            """)
    int revogarOutrasFamilias(@Param("usuarioId") Long usuarioId, @Param("familia") String familia,
            @Param("agora") LocalDateTime agora);

    @Modifying
    @Query("delete from RefreshToken t where t.expiraEm < :limite")
    int apagarExpiradosAntes(@Param("limite") LocalDateTime limite);
}