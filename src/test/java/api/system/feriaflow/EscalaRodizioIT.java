package api.system.feriaflow;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import api.system.feriaflow.service.FeriadosNacionaisCalculator;
import api.system.feriaflow.service.FeriadosNacionaisCalculator.FeriadoNacional;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.jwt.secret=segredo-de-teste-rodizio-com-mais-de-32-caracteres",
        "app.bootstrap-admin.email=admin-rodizio@feriaflow.test",
        "app.bootstrap-admin.senha=Admin@12345",
        "app.clt.habilitado=true",
        "app.feriados.consultar-api=false",
        "app.notificacoes.habilitado=false"
})
class EscalaRodizioIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    private static final String SENHA = "Forte@12345";
    private static final ZoneId FUSO_APP = ZoneId.of("America/Sao_Paulo");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Pattern ID = Pattern.compile("\"id\":(\\d+)");
    private static final Pattern TOKEN = Pattern.compile("\"token\":\"([^\"]+)\"");
    private static final Pattern CICLO = Pattern.compile("\"ciclo\":(\\d+)");
    private static final Pattern CODIGO = Pattern.compile("\"codigo\":\"([^\"]+)\"");

    @Value("${local.server.port}")
    int port;

    @Test
    void fluxoCompletoEscalaRodizio_hierarquiaCicloPorTitularEReinicio() throws Exception {
        String suf = UUID.randomUUID().toString().substring(0, 6);
        String adminToken = login("admin-rodizio@feriaflow.test", "Admin@12345");

        // 1. Validar classes padrão criadas pela V5
        HttpResponse<String> cargosResp = get("/api/cargos", adminToken);
        assertThat(cargosResp.statusCode()).isEqualTo(200);
        assertThat(cargosResp.body()).contains("CLASSE_I", "CLASSE_II", "CLASSE_III");

        long classe1Id = idDoCargoPorSigla(cargosResp.body(), "CLASSE_I");
        long classe2Id = idDoCargoPorSigla(cargosResp.body(), "CLASSE_II");
        long classe3Id = idDoCargoPorSigla(cargosResp.body(), "CLASSE_III");

        // 2. Criar setor exclusivo para o teste de rodízio
        HttpResponse<String> setorResp = post("/api/setores", adminToken,
                "{\"nome\":\"Rodizio-" + suf + "\",\"limiteSimultaneo\":3}");
        assertThat(setorResp.statusCode()).isEqualTo(201);
        long setorId = extrairId(setorResp.body());

        // 3. Criar 4 servidores: O (Classe I, Gestor), ANC (Classe I), R (Classe II), PR (Classe III)
        long oId = criarUsuario(adminToken, "O-" + suf, "o-" + suf + "@test.com", "GESTOR", setorId, classe1Id);
        long ancId = criarUsuario(adminToken, "ANC-" + suf, "anc-" + suf + "@test.com", "COLABORADOR", setorId,
                classe1Id);
        long rId = criarUsuario(adminToken, "R-" + suf, "r-" + suf + "@test.com", "COLABORADOR", setorId, classe2Id);
        long prId = criarUsuario(adminToken, "PR-" + suf, "pr-" + suf + "@test.com", "COLABORADOR", setorId, classe3Id);

        assertThat(put("/api/setores/" + setorId + "/gestor", adminToken, "{\"gestorId\":" + oId + "}").statusCode())
                .isEqualTo(200);

        String oToken = login("o-" + suf + "@test.com", SENHA);
        String ancToken = login("anc-" + suf + "@test.com", SENHA);
        String rToken = login("r-" + suf + "@test.com", SENHA);
        String prToken = login("pr-" + suf + "@test.com", SENHA);

        // 4. Criar e aprovar 3 períodos de férias para O e 1 para ANC, além de 1 para R
        LocalDate d1 = proximaSegundaUtil(LocalDate.now(FUSO_APP).plusDays(14));
        LocalDate d2 = d1.plusWeeks(3);
        LocalDate d3 = d1.plusWeeks(6);
        LocalDate d4 = d1.plusWeeks(9);

        long feriasO1 = solicitarEAprovarFerias(oToken, adminToken, d1, d1.plusDays(13));
        long feriasO2 = solicitarEAprovarFerias(oToken, adminToken, d2, d2.plusDays(13));
        long feriasO3 = solicitarEAprovarFerias(oToken, adminToken, d3, d3.plusDays(13));
        long feriasANC1 = solicitarEAprovarFerias(ancToken, adminToken, d2, d2.plusDays(13));
        long feriasR1 = solicitarEAprovarFerias(rToken, adminToken, d4, d4.plusDays(13));

        // 5. Colaborador pode visualizar o painel do próprio setor, mas não pode designar (403)
        assertThat(get("/api/rodizio/setores/" + setorId, prToken).statusCode()).isEqualTo(200);
        HttpResponse<String> tentativaColab = post("/api/rodizio/setores/" + setorId + "/designar", prToken,
                "{\"feriasId\":" + feriasO1 + ",\"substitutoId\":" + prId + "}");
        assertThat(tentativaColab.statusCode()).isEqualTo(403);

        // 6. Classe I (O) tentando assumir férias de Classe II (R) -> 422 HIERARQUIA_INVALIDA
        HttpResponse<String> superiorPorInferior = post("/api/rodizio/setores/" + setorId + "/designar", adminToken,
                "{\"feriasId\":" + feriasR1 + ",\"substitutoId\":" + oId + "}");
        assertThat(superiorPorInferior.statusCode()).isEqualTo(422);
        assertThat(extrair(CODIGO, superiorPorInferior.body())).isEqualTo("HIERARQUIA_INVALIDA");

        // 7. PR (Classe III) assume feriasO1 (O - Classe I) no Ciclo 1 -> 201
        HttpResponse<String> sub1 = post("/api/rodizio/setores/" + setorId + "/designar", oToken,
                "{\"feriasId\":" + feriasO1 + ",\"substitutoId\":" + prId + "}");
        assertThat(sub1.statusCode()).isEqualTo(201);
        assertThat(Integer.parseInt(extrair(CICLO, sub1.body()))).isEqualTo(1);

        // 8. PR tenta assumir feriasO2 antes de R assumir por O -> 409 SUBSTITUTO_JA_ASSUMIU_NO_CICLO
        HttpResponse<String> subRepetida = post("/api/rodizio/setores/" + setorId + "/designar", oToken,
                "{\"feriasId\":" + feriasO2 + ",\"substitutoId\":" + prId + "}");
        assertThat(subRepetida.statusCode()).isEqualTo(409);
        assertThat(extrair(CODIGO, subRepetida.body())).isEqualTo("SUBSTITUTO_JA_ASSUMIU_NO_CICLO");

        // 9. PR assume por ANC (outro titular Classe I) no mesmo período de feriasO2 -> 201 (ciclo independente)
        HttpResponse<String> subANC = post("/api/rodizio/setores/" + setorId + "/designar", oToken,
                "{\"feriasId\":" + feriasANC1 + ",\"substitutoId\":" + prId + "}");
        assertThat(subANC.statusCode()).isEqualTo(201);

        // 10. PR tenta solicitar férias próprias no período em que substitui O (d1..d1+13) -> 409 CONFLITO_ESCALA_RODIZIO
        HttpResponse<String> feriasConflito = post("/api/ferias", prToken,
                "{\"dataInicio\":\"" + d1 + "\",\"dataFim\":\"" + d1.plusDays(13) + "\"}");
        assertThat(feriasConflito.statusCode()).isEqualTo(409);
        assertThat(extrair(CODIGO, feriasConflito.body())).isEqualTo("CONFLITO_ESCALA_RODIZIO");

        // 11. R assume feriasO2 -> fecha o Ciclo 1 de O (todos os 2 elegíveis R e PR assumiram)
        HttpResponse<String> sub2 = post("/api/rodizio/setores/" + setorId + "/designar", oToken,
                "{\"feriasId\":" + feriasO2 + ",\"substitutoId\":" + rId + "}");
        assertThat(sub2.statusCode()).isEqualTo(201);

        // 12. Em feriasO3, o rodízio de O reinicia para o Ciclo 2 e PR volta a assumir -> 201 (ciclo=2)
        HttpResponse<String> sub3 = post("/api/rodizio/setores/" + setorId + "/designar", oToken,
                "{\"feriasId\":" + feriasO3 + ",\"substitutoId\":" + prId + "}");
        assertThat(sub3.statusCode()).isEqualTo(201);
        assertThat(Integer.parseInt(extrair(CICLO, sub3.body()))).isEqualTo(2);
    }

    private long criarUsuario(String adminToken, String nome, String email, String perfil, long setorId, long cargoId)
            throws Exception {
        HttpResponse<String> r = post("/api/usuarios", adminToken,
                "{\"nome\":\"" + nome + "\",\"email\":\"" + email + "\",\"senha\":\"" + SENHA + "\","
                        + "\"perfil\":\"" + perfil + "\",\"setorId\":" + setorId + ",\"cargoId\":" + cargoId
                        + ",\"dataAdmissao\":\"2020-01-10\"}");
        assertThat(r.statusCode()).isEqualTo(201);
        return extrairId(r.body());
    }

    private long solicitarEAprovarFerias(String solicitanteToken, String aprovadorToken, LocalDate ini, LocalDate fim)
            throws Exception {
        HttpResponse<String> req = post("/api/ferias", solicitanteToken,
                "{\"dataInicio\":\"" + ini + "\",\"dataFim\":\"" + fim + "\"}");
        assertThat(req.statusCode()).isEqualTo(201);
        long id = extrairId(req.body());
        HttpResponse<String> apr = put("/api/ferias/" + id + "/aprovar", aprovadorToken, "{}");
        assertThat(apr.statusCode()).isEqualTo(200);
        return id;
    }

    private static long idDoCargoPorSigla(String json, String sigla) {
        Matcher m = Pattern.compile("\\{\"id\":(\\d+),[^}]*\"sigla\":\"" + sigla + "\"").matcher(json);
        assertThat(m.find()).as("Cargo %s não encontrado em %s", sigla, json).isTrue();
        return Long.parseLong(m.group(1));
    }

    private static LocalDate proximaSegundaUtil(LocalDate ref) {
        LocalDate d = ref;
        while (d.getDayOfWeek() != DayOfWeek.MONDAY) {
            d = d.plusDays(1);
        }
        Set<LocalDate> feriados = new HashSet<>();
        feriados.addAll(FeriadosNacionaisCalculator.doAno(d.getYear()).stream().map(FeriadoNacional::data).toList());
        feriados.addAll(FeriadosNacionaisCalculator.doAno(d.getYear() + 1).stream().map(FeriadoNacional::data).toList());
        while (feriados.contains(d) || feriados.contains(d.plusDays(1)) || feriados.contains(d.plusDays(2))) {
            d = d.plusWeeks(1);
        }
        return d;
    }

    private String login(String email, String senha) throws Exception {
        HttpResponse<String> r = post("/api/auth/login", null,
                "{\"email\":\"" + email + "\",\"senha\":\"" + senha + "\"}");
        assertThat(r.statusCode()).isEqualTo(200);
        return extrair(TOKEN, r.body());
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> post(String path, String token, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> put(String path, String token, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static long extrairId(String body) {
        return Long.parseLong(extrair(ID, body));
    }

    private static String extrair(Pattern p, String body) {
        Matcher m = p.matcher(body);
        assertThat(m.find()).as("Padrão %s não encontrado em %s", p.pattern(), body).isTrue();
        return m.group(1);
    }
}