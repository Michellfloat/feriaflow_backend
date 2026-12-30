package api.system.feriaflow.notificacao;

import java.time.format.DateTimeFormatter;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.notificacao.CanalNotificacao.Mensagem;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Pessoa;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Tipo;

/**
 * Monta a mensagem e entrega pelos canais habilitados (eventos de cancelamento não vão para webhook compartilhado).
 * Roda APÓS o commit e em outra thread: só notifica o que de fato foi gravado e uma falha de e-mail/webhook
 * jamais desfaz ou atrasa a ação do usuário.
 */
@Service
public class NotificacaoService {

    private static final Logger log = LoggerFactory.getLogger(NotificacaoService.class);
    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final List<CanalNotificacao> canais;
    private final AppProperties props;

    public NotificacaoService(List<CanalNotificacao> canais, AppProperties props) {
        this.canais = canais;
        this.props = props;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void aoOcorrer(FeriasNotificacaoEvento evento) {
        notificar(evento);
    }

    /** Separado do listener para ser testável sem transação/assincronia. */
    public void notificar(FeriasNotificacaoEvento evento) {
        if (!props.notificacoes().habilitado() || evento.destinatarios().isEmpty()) {
            return;
        }
        boolean apenasEmail = evento.tipo() == Tipo.CANCELADA
                || evento.tipo() == Tipo.RODIZIO_CANCELADO_FERIAS;
        Mensagem mensagem = montar(evento);
        for (CanalNotificacao canal : canais) {
            try {
                if (apenasEmail && canal instanceof WebhookCanal) {
                    continue;
                }
                if (canal.habilitado()) {
                    canal.enviar(mensagem);
                }
            } catch (Exception e) {
                log.warn("Canal {} falhou: {}", canal.getClass().getSimpleName(), e.getMessage());
            }
        }
    }

    Mensagem montar(FeriasNotificacaoEvento e) {
        String periodo = e.inicio().format(DATA_BR) + " a " + e.fim().format(DATA_BR) + " (" + e.dias()
                + (e.dias() == 1 ? " dia)" : " dias)");
        String base = props.frontendUrl();
        List<Pessoa> para = e.destinatarios();
        return switch (e.tipo()) {
            case NOVA_SOLICITACAO -> new Mensagem(para,
                    "Nova solicitação de férias: " + e.colaboradorNome(),
                    e.colaboradorNome() + " (" + e.setorNome() + ") solicitou férias de " + periodo
                            + ".\nAprove ou rejeite em: " + base + "/gestor/aprovacoes");
            case APROVADA -> new Mensagem(para,
                    "Suas férias foram aprovadas",
                    "Suas férias de " + periodo + " foram aprovadas por " + e.decididoPorNome()
                            + ".\nDetalhes em: " + base + "/minhas-ferias");
            case REJEITADA -> new Mensagem(para,
                    "Sua solicitação de férias foi rejeitada",
                    "Sua solicitação de " + periodo + " foi rejeitada por " + e.decididoPorNome()
                            + ".\nMotivo: " + e.motivo() + "\nDetalhes em: " + base + "/minhas-ferias");
            case CANCELADA -> {
                String linhaMotivo = (e.motivo() != null && !e.motivo().isBlank())
                        ? "\nMotivo: " + e.motivo()
                        : "";
                yield new Mensagem(para,
                        "Suas férias aprovadas foram canceladas",
                        "Suas férias aprovadas de " + periodo + " foram canceladas por " + e.decididoPorNome()
                                + "." + linhaMotivo + "\nDetalhes em: " + base + "/minhas-ferias");
            }
            case RODIZIO_CANCELADO_FERIAS -> new Mensagem(para,
                    "Substituição na Escala Rodízio cancelada",
                    "A sua designação como substituto(a) de " + e.colaboradorNome() + " (" + e.setorNome()
                            + ") no período de " + periodo + " foi cancelada por " + e.decididoPorNome()
                            + ", pois as férias do titular foram canceladas."
                            + "\nConfira a escala atualizada em: " + base + "/rodizio");
        };
    }
}