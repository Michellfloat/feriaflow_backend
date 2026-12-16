package api.system.feriaflow.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * Cargo hierárquico do servidor.
 * {@code nivelHierarquico}: quanto menor o número, mais alto o cargo (1 = Classe I, 2 = Classe II, 3 = Classe III...).
 */
@Entity
@Table(name = "cargos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class Cargo extends BaseEntity {

    @Column(nullable = false, unique = true, length = 120)
    private String nome;

    @Column(nullable = false, unique = true, length = 20)
    private String sigla;

    @Column(name = "nivel_hierarquico", nullable = false)
    private Integer nivelHierarquico;

    @Column(length = 255)
    private String descricao;

    @Column(nullable = false)
    @Builder.Default
    private Boolean ativo = true;
}