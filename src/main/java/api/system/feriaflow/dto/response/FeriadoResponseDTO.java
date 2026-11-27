package api.system.feriaflow.dto.response;

import java.time.LocalDate;

import api.system.feriaflow.model.enums.OrigemFeriado;

/** {@code id} Ã© nulo para feriados nacionais calculados localmente (plano B quando a BrasilAPI estÃ¡ fora). */
public record FeriadoResponseDTO(Long id, LocalDate data, String nome, OrigemFeriado origem, boolean recorrente) {
}