package api.system.feriaflow.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import api.system.feriaflow.config.AppProperties;

/** Consome https://brasilapi.com.br/api/feriados/v1/{ano} com timeouts curtos (nunca trava o pedido do usuÃ¡rio). */
@Component
public class BrasilApiFeriadosClient implements FeriadosApiClient {

    /** Formato da BrasilAPI: [{"date":"2026-01-01","name":"ConfraternizaÃ§Ã£o mundial","type":"national"}]. */
    record Item(LocalDate date, String name) {
    }

    private final RestClient restClient;

    public BrasilApiFeriadosClient(AppProperties props) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.restClient = RestClient.builder()
                .baseUrl(props.feriados().brasilApiUrl())
                .requestFactory(factory)
                .build();
    }

    @Override
    public List<FeriadoExterno> buscar(int ano) {
        Item[] itens = restClient.get().uri("/{ano}", ano).retrieve().body(Item[].class);
        if (itens == null) {
            return List.of();
        }
        return java.util.Arrays.stream(itens)
                .filter(i -> i.date() != null && i.name() != null)
                .map(i -> new FeriadoExterno(i.date(), i.name()))
                .toList();
    }
}