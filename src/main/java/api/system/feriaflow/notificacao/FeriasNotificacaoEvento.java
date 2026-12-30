package api.system.feriaflow.notificacao;

import java.time.LocalDate;
import java.util.List;

/**
 * Evento de domínio publicado dentro da transação de férias e consumido SOMENTE após o commit.
 * Carrega apenas valores simples (sem entidades), pois é tratado fora da transação e de forma assíncrona.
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
        NOVA_SOLICITACAO,
        APROVADA,
        REJEITADA,
        CANCELADA,
        RODIZIO_CANCELADO_FERIAS
    }

    public record Pessoa(String nome, String email) {
    }
}