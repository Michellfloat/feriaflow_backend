package api.system.feriaflow.notificacao;

import java.net.http.HttpClient;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import api.system.feriaflow.config.AppProperties;

/**
 * Webhook genÃ©rico: POST {"text": "..."}. CompatÃ­vel com o Incoming Webhook do Slack e com webhooks do
 * Microsoft Teams que aceitam o campo "text".
 */
@Component
public class WebhookCanal implements CanalNotificacao {

    private static final Logger log = LoggerFactory.getLogger(WebhookCanal.class);

    private final AppProperties props;
    private final RestClient restClient;

    public WebhookCanal(AppProperties props) {
        this.props = props;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public boolean habilitado() {
        String url = props.notificacoes().webhook().url();
        return url != null && !url.isBlank();
    }

    @Override
    public void enviar(Mensagem mensagem) {
        try {
            String texto = "*" + mensagem.assunto() + "*\n" + mensagem.texto();
            restClient.post()
                    .uri(props.notificacoes().webhook().url())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"text\":\"" + escaparJson(texto) + "\"}")
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.warn("Falha ao chamar o webhook de notificaÃ§Ã£o: {}", e.getMessage());
        }
    }

    static String escaparJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}