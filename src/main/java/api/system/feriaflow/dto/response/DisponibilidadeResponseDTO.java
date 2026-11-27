package api.system.feriaflow.dto.response;

import java.time.LocalDate;

/**
 * Pré-validação para a tela "Solicitar Férias": mostra a quantidade de dias e se o pedido seria aceito,
 * sem criar nada. {@code codigo}/{@code mensagem} só vêm preenchidos quando {@code disponivel} é falso.
 */
public record DisponibilidadeResponseDTO(
        LocalDate dataInicio,
        LocalDate dataFim,
        long dias,
        boolean disponivel,
        String codigo,
        String mensagem) {
}
