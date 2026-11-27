package api.system.feriaflow.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "setores")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class Setor extends BaseEntity {

    @Column(nullable = false, unique = true, length = 100)
    private String nome;

    @Column(name = "limite_simultaneo", nullable = false)
    private Integer limiteSimultaneo;

    /** ManyToOne: um mesmo gestor pode gerir mais de um setor (melhoria futura já suportada pelo modelo). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gestor_id")
    private Usuario gestor;
}
