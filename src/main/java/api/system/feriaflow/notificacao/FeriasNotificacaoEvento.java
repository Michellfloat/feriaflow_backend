package api.system.feriaflow.notificacao;

import java.time.LocalDate;
import java.util.List;

/**
 * Evento de domÃ­nio publicado dentro da transaÃ§Ã£o de fÃ©rias e consumido SOMENTE apÃ³s o commit.
 * Carrega apenas valores simples (sem entidades), pois Ã© tratado fora da transaÃ§Ã£o e de forma assÃ­ncrona.
 */
public record FeriasNotificacaoEvento(
        Tipo tipo,
        Long feriasId,
        String colaboradorNome,
        String setorNome,
        LocalDate inicio,
        LocalDate fim,
        long dias,
        List<Pessoa> destinatarios,
        String decididoPorNome,
        String motivo) {

    public enum Tipo {
        NOVA_SOLICITACAO, APROVADA, REJEITADA
    }

    public record Pessoa(String nome, String email) {
    }
}