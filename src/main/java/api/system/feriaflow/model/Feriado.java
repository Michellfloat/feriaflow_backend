package api.system.feriaflow.model;

import java.time.LocalDate;

import api.system.feriaflow.model.enums.OrigemFeriado;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "feriados")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class Feriado extends BaseEntity {

    @Column(nullable = false)
    private LocalDate data;

    @Column(nullable = false, length = 150)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrigemFeriado origem;

    /** Feriado local que se repete todo ano no mesmo dia/mÃªs (ex.: aniversÃ¡rio da cidade). */
    @Column(nullable = false)
    @Builder.Default
    private Boolean recorrente = false;
}