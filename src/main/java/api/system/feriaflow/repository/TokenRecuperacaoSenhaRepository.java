package api.system.feriaflow.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import api.system.feriaflow.model.TokenRecuperacaoSenha;

public interface TokenRecuperacaoSenhaRepository extends JpaRepository<TokenRecuperacaoSenha, Long> {

    @Query("SELECT t FROM TokenRecuperacaoSenha t JOIN FETCH t.usuario WHERE t.tokenHash = :hash")
    Optional<TokenRecuperacaoSenha> findByTokenHashComUsuario(@Param("hash") String hash);

    @Modifying
    @Query("UPDATE TokenRecuperacaoSenha t SET t.usadoEm = :agora WHERE t.usuario.id = :usuarioId AND t.usadoEm IS NULL")
    int invalidarAbertosDoUsuario(@Param("usuarioId") Long usuarioId, @Param("agora") LocalDateTime agora);

    @Modifying
    @Query("DELETE FROM TokenRecuperacaoSenha t WHERE t.expiraEm < :limite")
    int removerExpiradosAntesDe(@Param("limite") LocalDateTime limite);
}