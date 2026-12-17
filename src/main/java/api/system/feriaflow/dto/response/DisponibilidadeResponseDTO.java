package api.system.feriaflow.dto.response;

import java.time.LocalDate;

/**
 * Pré-validação para a tela "Solicitar Férias": mostra a quantidade de dias e se o pedido seria aceito,
 * sem criar nada. {@code codigo}/{@code mensagem} vêm preenchidos quando {@code disponivel} é falso.
 * {@code alertaQuorum} vem preenchido quando o período compromete o quórum mínimo da classe hierárquica.
 */
public record DisponibilidadeResponseDTO(
        LocalDate dataInicio,
        LocalDate dataFim,
        long dias,
        boolean disponivel,
        String codigo,
        String mensagem,
        String alertaQuorum) {

    /** Retrocompatibilidade com chamadas anteriores à V7. */
    public DisponibilidadeResponseDTO(LocalDate dataInicio, LocalDate dataFim, long dias,
            boolean disponivel, String codigo, String mensagem) {
        this(dataInicio, dataFim, dias, disponivel, codigo, mensagem, null);
    }
}