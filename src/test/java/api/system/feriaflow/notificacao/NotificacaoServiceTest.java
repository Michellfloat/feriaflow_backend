package api.system.feriaflow.notificacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import api.system.feriaflow.PropsTeste;
import api.system.feriaflow.notificacao.CanalNotificacao.Mensagem;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Pessoa;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Tipo;

@ExtendWith(MockitoExtension.class)
class NotificacaoServiceTest {

    @Mock CanalNotificacao email;
    @Mock CanalNotificacao webhook;

    private NotificacaoService service;

    @BeforeEach
    void setUp() {
        service = new NotificacaoService(List.of(email, webhook), PropsTeste.comNotificacoes(true));
    }

    private static FeriasNotificacaoEvento evento(Tipo tipo, List<Pessoa> para, String motivo) {
        return new FeriasNotificacaoEvento(tipo, 1L, "Ana Souza", "TI", LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 10), 10, para, "Gil Gestor", motivo);
    }

    private static final List<Pessoa> GESTORES = List.of(new Pessoa("Gil", "gil@x.com"));

    @Test
    void comNotificacoesDesligadasNenhumCanalEhAcionado() {
        service = new NotificacaoService(List.of(email, webhook), PropsTeste.comNotificacoes(false));

        service.notificar(evento(Tipo.NOVA_SOLICITACAO, GESTORES, null));

        verifyNoInteractions(email, webhook);
    }

    @Test
    void semDestinatariosNaoEnviaNada() {
        service.notificar(evento(Tipo.NOVA_SOLICITACAO, List.of(), null));
        verifyNoInteractions(email, webhook);
    }

    @Test
    void enviaSomenteParaOsCanaisHabilitados() {
        when(email.habilitado()).thenReturn(true);
        when(webhook.habilitado()).thenReturn(false);

        service.notificar(evento(Tipo.NOVA_SOLICITACAO, GESTORES, null));

        verify(email).enviar(any(Mensagem.class));
        verify(webhook, never()).enviar(any());
    }

    @Test
    void falhaEmUmCanalNaoImpedeOsDemais() {
        when(email.habilitado()).thenReturn(true);
        when(webhook.habilitado()).thenReturn(true);
        doThrow(new IllegalStateException("smtp fora")).when(email).enviar(any());

        service.notificar(evento(Tipo.NOVA_SOLICITACAO, GESTORES, null));

        verify(webhook).enviar(any(Mensagem.class));
    }

    @Test
    void novaSolicitacaoAvisaOGestorComPeriodoELinkDeAprovacao() {
        Mensagem m = service.montar(evento(Tipo.NOVA_SOLICITACAO, GESTORES, null));

        assertThat(m.para()).extracting(Pessoa::email).containsExactly("gil@x.com");
        assertThat(m.assunto()).contains("Ana Souza");
        assertThat(m.texto()).contains("01/12/2026 a 10/12/2026 (10 dias)")
                .contains("TI")
                .contains("http://localhost:5173/gestor/aprovacoes");
    }

    @Test
    void aprovacaoAvisaOColaboradorEQuemAprovou() {
        Mensagem m = service.montar(evento(Tipo.APROVADA, List.of(new Pessoa("Ana", "ana@x.com")), null));

        assertThat(m.assunto()).containsIgnoringCase("aprovadas");
        assertThat(m.texto()).contains("Gil Gestor").contains("/minhas-ferias");
    }

    @Test
    void rejeicaoInformaOMotivo() {
        Mensagem m = service.montar(evento(Tipo.REJEITADA, List.of(new Pessoa("Ana", "ana@x.com")),
                "Pico de demanda"));

        assertThat(m.assunto()).containsIgnoringCase("rejeitada");
        assertThat(m.texto()).contains("Motivo: Pico de demanda");
    }

    @Test
    void umDiaUsaSingular() {
        FeriasNotificacaoEvento e = new FeriasNotificacaoEvento(Tipo.APROVADA, 1L, "Ana", "TI",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), 1, GESTORES, "Gil", null);
        assertThat(service.montar(e).texto()).contains("(1 dia)");
    }

    @Test
    void webhookEscapaAspasQuebrasDeLinhaEBarras() {
        assertThat(WebhookCanal.escaparJson("Ana \"A\"\nTI\\x\t")).isEqualTo("Ana \\\"A\\\"\\nTI\\\\x\\t");
        assertThat(WebhookCanal.escaparJson("\u0001")).isEqualTo("\\u0001");
    }
}