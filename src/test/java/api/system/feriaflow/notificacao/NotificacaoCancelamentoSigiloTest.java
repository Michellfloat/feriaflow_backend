package api.system.feriaflow.notificacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.notificacao.CanalNotificacao.Mensagem;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Pessoa;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Tipo;

class NotificacaoCancelamentoSigiloTest {

    private AppProperties props;
    private EmailCanal emailCanal;
    private WebhookCanal webhookCanal;
    private NotificacaoService service;

    @BeforeEach
    void setUp() {
        props = mock(AppProperties.class, RETURNS_DEEP_STUBS);
        when(props.notificacoes().habilitado()).thenReturn(true);
        when(props.frontendUrl()).thenReturn("https://app.feriaflow.local");

        emailCanal = mock(EmailCanal.class);
        webhookCanal = mock(WebhookCanal.class);
        when(emailCanal.habilitado()).thenReturn(true);
        when(webhookCanal.habilitado()).thenReturn(true);

        service = new NotificacaoService(List.of(emailCanal, webhookCanal), props);
    }

    @Test
    void canceladaEnviaApenasEmailComMotivoENuncaWebhook() {
        FeriasNotificacaoEvento ev = new FeriasNotificacaoEvento(
                Tipo.CANCELADA, 10L, "Ana Souza", "Operações",
                LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 10), 10,
                List.of(new Pessoa("Ana Souza", "ana@empresa.com")),
                "Gil Gestor", "Motivo confidencial");

        Mensagem m = service.montar(ev);
        assertThat(m.assunto()).containsIgnoringCase("canceladas");
        assertThat(m.texto())
                .contains("Gil Gestor")
                .contains("Motivo: Motivo confidencial")
                .contains("https://app.feriaflow.local/minhas-ferias");

        service.notificar(ev);
        verify(emailCanal).enviar(any(Mensagem.class));
        verifyNoInteractions(webhookCanal);
    }

    @Test
    void canceladaSemMotivoNaoImprimeTextoNull() {
        FeriasNotificacaoEvento ev = new FeriasNotificacaoEvento(
                Tipo.CANCELADA, 10L, "Ana Souza", "Operações",
                LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 10), 10,
                List.of(new Pessoa("Ana Souza", "ana@empresa.com")),
                "Gil Gestor", null);

        Mensagem m = service.montar(ev);
        assertThat(m.texto()).doesNotContain("Motivo:").doesNotContain("null");
    }

    @Test
    void rodizioCanceladoEnviaApenasEmailSemMotivoENuncaWebhook() {
        FeriasNotificacaoEvento ev = new FeriasNotificacaoEvento(
                Tipo.RODIZIO_CANCELADO_FERIAS, 10L, "Ana Souza", "Operações",
                LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 10), 10,
                List.of(new Pessoa("Bruno Lima", "bruno@empresa.com")),
                "Gil Gestor", "SEGREDO-NAO-DEVE-VAZAR");

        Mensagem m = service.montar(ev);
        assertThat(m.assunto()).containsIgnoringCase("cancelada");
        assertThat(m.texto())
                .contains("Ana Souza")
                .contains("Operações")
                .contains("01/02/2027 a 10/02/2027")
                .contains("https://app.feriaflow.local/rodizio")
                .doesNotContain("SEGREDO-NAO-DEVE-VAZAR")
                .doesNotContain("Motivo:");

        service.notificar(ev);
        verify(emailCanal).enviar(any(Mensagem.class));
        verifyNoInteractions(webhookCanal);
    }
}