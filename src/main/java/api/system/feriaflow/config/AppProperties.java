package api.system.feriaflow.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue Jwt jwt,
        @DefaultValue Refresh refresh,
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
            @DefaultValue("15") long expirationMinutes,
            @DefaultValue("feriaflow-api") String issuer) {
    }

    /**
     * SessÃ£o renovÃ¡vel em cookie HttpOnly. O access token (JWT) Ã© curto e fica sÃ³ em memÃ³ria no front; o refresh
     * token (opaco, rotativo) vive neste cookie, que o JavaScript nÃ£o consegue ler.
     */
    public record Refresh(
            @DefaultValue("ff_refresh") String cookieNome,
            /** true em produÃ§Ã£o (HTTPS). Em HTTP puro o navegador descarta o cookie Secure. */
            @DefaultValue("true") boolean cookieSecure,
            /** Strict: front e API no mesmo "site" (ex.: app.empresa.com e api.empresa.com). None sÃ³ com HTTPS. */
            @DefaultValue("Strict") String sameSite,
            /** DuraÃ§Ã£o mÃ¡xima (absoluta) da sessÃ£o sem "manter conectado". */
            @DefaultValue("12") long ttlSessaoHoras,
            /** DuraÃ§Ã£o mÃ¡xima (absoluta) com "manter conectado". */
            @DefaultValue("30") long ttlLembrarDias,
            /** TolerÃ¢ncia para duas abas renovarem com o mesmo cookie ao mesmo tempo. */
            @DefaultValue("10") long graceSegundos) {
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

    /** Valores padrão (útil em testes). */
    public static AppProperties padrao() {
        return new AppProperties(
                new Jwt("x".repeat(32), 15, "feriaflow-api"),
                new Refresh("ff_refresh", true, "Strict", 12, 30, 10),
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