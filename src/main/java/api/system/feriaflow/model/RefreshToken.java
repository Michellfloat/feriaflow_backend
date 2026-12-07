package api.system.feriaflow.model;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/** Token de renovaÃ§Ã£o de sessÃ£o. O valor em claro sÃ³ existe no cookie do navegador; aqui fica o hash. */
@Entity
@Table(name = "refresh_tokens")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class RefreshToken extends BaseEntity {

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "familia_id", nullable = false, length = 36)
    private String familiaId;

    /** "Manter conectado": cookie persistente (dias) em vez de cookie de sessÃ£o. */
    @Column(nullable = false)
    @Builder.Default
    private Boolean persistente = false;

    /** Limite ABSOLUTO da sessÃ£o: a rotaÃ§Ã£o nÃ£o o estende. */
    @Column(name = "expira_em", nullable = false)
    private LocalDateTime expiraEm;

    @Column(name = "usado_em")
    private LocalDateTime usadoEm;

    @Column(name = "revogado_em")
    private LocalDateTime revogadoEm;

    @Column(name = "user_agent", length = 200)
    private String userAgent;
}