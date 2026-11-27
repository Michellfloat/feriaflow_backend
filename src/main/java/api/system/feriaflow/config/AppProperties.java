package api.system.feriaflow.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue Jwt jwt,
        @DefaultValue Cors cors,
        @DefaultValue Ferias ferias,
        @DefaultValue BootstrapAdmin bootstrapAdmin,
        @DefaultValue Clt clt,
        @DefaultValue RegistroPublico registroPublico,
        @DefaultValue Feriados feriados,
        @DefaultValue Notificacoes notificacoes,
        @DefaultValue("http://localhost:5173") String frontendUrl,
        @DefaultValue("America/Sao_Paulo") String timezone) {

    public record Jwt(
            @DefaultValue("") String secret,
            @DefaultValue("60") long expirationMinutes,
            @DefaultValue("feriaflow-api") String issuer) {
    }

    public record Cors(@DefaultValue("http://localhost:5173") List<String> allowedOrigins) {
    }

    public record Ferias(@DefaultValue("30") int maxDiasPorSolicitacao) {
    }

    public record BootstrapAdmin(
            @DefaultValue("Administrador") String nome,
            @DefaultValue("") String email,
            @DefaultValue("") String senha) {
    }

    public record Clt(@DefaultValue("true") boolean habilitado) {
    }

    public record RegistroPublico(@DefaultValue("true") boolean habilitado) {
    }

    public record Feriados(
            @DefaultValue("true") boolean consultarApi,
            @DefaultValue("https://brasilapi.com.br/api/feriados/v1") String brasilApiUrl) {
    }

    public record Notificacoes(
            @DefaultValue("false") boolean habilitado,
            @DefaultValue Email email,
            @DefaultValue Webhook webhook) {

        public record Email(
                @DefaultValue("false") boolean habilitado,
                @DefaultValue("no-reply@feriaflow.local") String remetente) {
        }

        public record Webhook(@DefaultValue("") String url) {
        }
    }

    /** Valores padrÃ£o (Ãºtil em testes). */
    public static AppProperties padrao() {
        return new AppProperties(
                new Jwt("x".repeat(32), 60, "feriaflow-api"),
                new Cors(List.of("http://localhost:5173")),
                new Ferias(30),
                new BootstrapAdmin("Administrador", "", ""),
                new Clt(true),
                new RegistroPublico(true),
                new Feriados(false, "https://brasilapi.com.br/api/feriados/v1"),
                new Notificacoes(false, new Notificacoes.Email(false, "no-reply@feriaflow.local"),
                        new Notificacoes.Webhook("")),
                "http://localhost:5173",
                "America/Sao_Paulo");
    }
}