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

/**
 * Monta a mensagem e entrega por todos os canais habilitados.
 * Roda APÃ“S o commit e em outra thread: sÃ³ notifica o que de fato foi gravado e uma falha de e-mail/webhook
 * jamais desfaz ou atrasa a aÃ§Ã£o do usuÃ¡rio.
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

    /** Separado do listener para ser testÃ¡vel sem transaÃ§Ã£o/assincronia. */
    public void notificar(FeriasNotificacaoEvento evento) {
        if (!props.notificacoes().habilitado() || evento.destinatarios().isEmpty()) {
            return;
        }
        Mensagem mensagem = montar(evento);
        for (CanalNotificacao canal : canais) {
            try {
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
                    "Nova solicitaÃ§Ã£o de fÃ©rias: " + e.colaboradorNome(),
                    e.colaboradorNome() + " (" + e.setorNome() + ") solicitou fÃ©rias de " + periodo
                            + ".\nAprove ou rejeite em: " + base + "/gestor/aprovacoes");
            case APROVADA -> new Mensagem(para,
                    "Suas fÃ©rias foram aprovadas",
                    "Suas fÃ©rias de " + periodo + " foram aprovadas por " + e.decididoPorNome()
                            + ".\nDetalhes em: " + base + "/minhas-ferias");
            case REJEITADA -> new Mensagem(para,
                    "Sua solicitaÃ§Ã£o de fÃ©rias foi rejeitada",
                    "Sua solicitaÃ§Ã£o de " + periodo + " foi rejeitada por " + e.decididoPorNome()
                            + ".\nMotivo: " + e.motivo() + "\nDetalhes em: " + base + "/minhas-ferias");
        };
    }
}