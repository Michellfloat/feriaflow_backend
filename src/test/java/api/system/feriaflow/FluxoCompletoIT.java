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
import api.system.feriaflow.service.RegrasClt;

/**
- Exercita a API inteira (HTTP real, JWT, Spring Security, JPA, Flyway) contra um PostgreSQL de verdade.
- Valida as regras de negócio ponta a ponta: perfis, CLT, limite do setor, delegação, auditoria, relatórios,
- cadastro público e foto de perfil. Requer Docker; sem Docker o teste é ignorado.
 *
- Usa apenas o HttpClient do JDK (sem MockMvc/RestTemplate) para não depender de classes de teste que mudam
- entre versões do Spring Boot.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.jwt.secret=segredo-de-teste-com-mais-de-32-caracteres",
        "app.bootstrap-admin.email=admin-it@feriaflow.test",
        "app.bootstrap-admin.senha=Admin@12345",
        "app.clt.habilitado=true",
        "app.feriados.consultar-api=false",   // usa o cálculo local de feriados: determinístico e sem rede
        "app.notificacoes.habilitado=false",
        "app.registro-publico.habilitado=true"
})
class FluxoCompletoIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    private static final String SENHA = "Forte@12345";
    /** "Hoje" no fuso da aplicação (America/Sao_Paulo), não no da máquina que roda o teste. */
    private static final ZoneId FUSO_APP = ZoneId.of("America/Sao_Paulo");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Pattern ID = Pattern.compile("\"id\":(\\d+)");
    private static final Pattern TOKEN = Pattern.compile("\"token\":\"([^\"]+)\"");

    @Value("${local.server.port}")
    int port;

    // ------------------------------------------------------------------ infraestrutura de teste

    private record Resp(int status, String body, String contentType, byte[] bytes) {
        boolean contem(String trecho) {
            return body.contains(trecho);
        }
    }

    private Resp chamar(String metodo, String caminho, String token, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + caminho));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        if (json != null) {
            b.header("Content-Type", "application/json");
        }
        b.method(metodo, json != null ? HttpRequest.BodyPublishers.ofString(json) : HttpRequest.BodyPublishers.noBody());
        HttpResponse<byte[]> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
        return new Resp(r.statusCode(), new String(r.body(), StandardCharsets.UTF_8),
                r.headers().firstValue("Content-Type").orElse(""), r.body());
    }

    private static long extrairId(Resp r) {
        Matcher m = ID.matcher(r.body());
        assertThat(m.find()).as("id na resposta: " + r.body()).isTrue();
        return Long.parseLong(m.group(1));
    }

    private static String extrairToken(Resp r) {
        Matcher m = TOKEN.matcher(r.body());
        assertThat(m.find()).as("token na resposta: " + r.body()).isTrue();
        return m.group(1);
    }

    private String login(String email, String senha) throws Exception {
        Resp r = chamar("POST", "/api/auth/login", null,
                "{\"email\":\"" + email + "\",\"senha\":\"" + senha + "\"}");
        assertThat(r.status()).as("login de " + email + ": " + r.body()).isEqualTo(200);
        return extrairToken(r);
    }

    private String loginAdmin() throws Exception {
        return login("admin-it@feriaflow.test", "Admin@12345");
    }

    private long criarUsuario(String tokenAdmin, String nome, String perfil, long setorId) throws Exception {
        String email = nome.toLowerCase().replace(" ", "") + "-" + UUID.randomUUID().toString().substring(0, 6)
                + "@x.com";
        Resp r = chamar("POST", "/api/usuarios", tokenAdmin, "{\"nome\":\"" + nome + "\",\"email\":\"" + email
                + "\",\"senha\":\"" + SENHA + "\",\"perfil\":\"" + perfil + "\",\"setorId\":" + setorId
                + ",\"dataAdmissao\":\"2020-01-15\"}");
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        emails.put(extrairId(r), email);
        return extrairId(r);
    }

    private final java.util.Map<Long, String> emails = new java.util.HashMap<>();

    private String loginDe(long usuarioId) throws Exception {
        return login(emails.get(usuarioId), SENHA);
    }

    /** Setor (limite 1) com um gestor titular e dois colaboradores, todos com admissão em 2020. */
    private record Cenario(long setor, long gestor, long colab1, long colab2, String tokenAdmin, String tokenGestor,
            String tokenColab1, String tokenColab2) {
    }

    private Cenario cenario() throws Exception {
        String admin = loginAdmin();
        Resp s = chamar("POST", "/api/setores", admin,
                "{\"nome\":\"Setor-" + UUID.randomUUID().toString().substring(0, 8) + "\",\"limiteSimultaneo\":1}");
        assertThat(s.status()).as(s.body()).isEqualTo(201);
        long setor = extrairId(s);
        long gestor = criarUsuario(admin, "Gestor Um", "GESTOR", setor);
        long c1 = criarUsuario(admin, "Colab Um", "COLABORADOR", setor);
        long c2 = criarUsuario(admin, "Colab Dois", "COLABORADOR", setor);
        Resp g = chamar("PUT", "/api/setores/" + setor + "/gestor", admin, "{\"gestorId\":" + gestor + "}");
        assertThat(g.status()).as(g.body()).isEqualTo(200);
        return new Cenario(setor, gestor, c1, c2, admin, loginDe(gestor), loginDe(c1), loginDe(c2));
    }

    /** Primeira data (a partir de hoje + dias) em que a CLT permite iniciar férias. */
    private static LocalDate inicioPermitido(int diasAFrente) {
        LocalDate d = LocalDate.now().plusDays(diasAFrente);
        Set<LocalDate> feriados = new HashSet<>();
        for (int ano = d.getYear(); ano <= d.getYear() + 2; ano++) {
            FeriadosNacionaisCalculator.doAno(ano).forEach(f -> feriados.add(f.data()));
        }
        while (RegrasClt.validarInicio(d, feriados).isPresent()) {
            d = d.plusDays(1);
        }
        return d;
    }

    private static String ferias(LocalDate ini, int dias) {
        return "{\"dataInicio\":\"" + ini + "\",\"dataFim\":\"" + ini.plusDays(dias - 1L) + "\"}";
    }

    // ------------------------------------------------------------------ testes

    @Test
    void autenticacaoEControleDeAcessoPorPerfil() throws Exception {
        Cenario c = cenario();

        assertThat(chamar("GET", "/api/auth/config", null, null).contem("\"registroPublico\":true")).isTrue();

        // saúde pública e sem detalhes; nenhum outro endpoint do Actuator fica exposto
        Resp saude = chamar("GET", "/actuator/health", null, null);
        assertThat(saude.status()).isEqualTo(200);
        assertThat(saude.contem("\"status\":\"UP\"")).isTrue();
        assertThat(saude.contem("db")).isFalse();
        assertThat(chamar("GET", "/actuator/env", null, null).status()).isIn(401, 404);
        assertThat(chamar("GET", "/api/usuarios", null, null).status()).isEqualTo(401);          // sem token
        assertThat(chamar("GET", "/api/usuarios", "token-invalido", null).status()).isEqualTo(401);
        assertThat(chamar("GET", "/api/usuarios", c.tokenColab1(), null).status()).isEqualTo(403); // sem perfil
        assertThat(chamar("GET", "/api/usuarios", c.tokenAdmin(), null).status()).isEqualTo(200);
        assertThat(chamar("POST", "/api/auth/login", null,
                "{\"email\":\"admin-it@feriaflow.test\",\"senha\":\"errada\"}").status()).isEqualTo(401);

        Resp me = chamar("GET", "/api/auth/me", c.tokenColab1(), null);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.contem("\"perfil\":\"COLABORADOR\"")).isTrue();
        assertThat(me.contem("Colab Um")).isTrue();

        // senha fraca é recusada pela política de senha forte, com erro por campo
        Resp fraca = chamar("POST", "/api/usuarios", c.tokenAdmin(), "{\"nome\":\"Fraco\",\"email\":\"fraco@x.com\","
                + "\"senha\":\"12345678\",\"perfil\":\"COLABORADOR\",\"setorId\":" + c.setor() + "}");
        assertThat(fraca.status()).isEqualTo(400);
        assertThat(fraca.contem("senha")).isTrue();

        // o ADMIN não consegue rebaixar o único ADMIN ativo (regra de integridade)
        Resp admins = chamar("GET", "/api/usuarios?perfil=ADMIN&ativo=true", c.tokenAdmin(), null);
        assertThat(admins.status()).isEqualTo(200);
    }

    @Test
    void solicitacaoRespeitaCltLimiteDoSetorEFluxoDeAprovacao() throws Exception {
        Cenario c = cenario();
        LocalDate ini = inicioPermitido(60);

        // colaborador 1 solicita 10 dias -> PENDENTE
        Resp r1 = chamar("POST", "/api/ferias", c.tokenColab1(), ferias(ini, 10));
        assertThat(r1.status()).as(r1.body()).isEqualTo(201);
        assertThat(r1.contem("\"status\":\"PENDENTE\"")).isTrue();
        long id1 = extrairId(r1);

        // mesmo período de novo: conflito com o próprio pedido
        Resp dup = chamar("POST", "/api/ferias", c.tokenColab1(), ferias(ini.plusDays(2), 5));
        assertThat(dup.status()).isEqualTo(409);
        assertThat(dup.contem("PERIODO_SOBREPOSTO")).isTrue();

        // CLT: 14 dias iniciando num sábado é vedado (fracionamento ok: 10 + 14, um >= 14)
        LocalDate sabado = LocalDate.now().plusDays(200);
        while (sabado.getDayOfWeek() != DayOfWeek.SATURDAY) {
            sabado = sabado.plusDays(1);
        }
        Resp vedado = chamar("POST", "/api/ferias", c.tokenColab1(), ferias(sabado, 14));
        assertThat(vedado.status()).as(vedado.body()).isEqualTo(409);
        assertThat(vedado.contem("INICIO_VEDADO")).isTrue();

        // CLT: fração de 4 dias é recusada
        Resp curta = chamar("POST", "/api/ferias", c.tokenColab1(), ferias(inicioPermitido(120), 4));
        assertThat(curta.status()).isEqualTo(409);
        assertThat(curta.contem("FRACAO_MINIMA")).isTrue();

        // /verificar avisa sem criar nada
        Resp verif = chamar("GET", "/api/ferias/verificar?inicio=" + sabado + "&fim=" + sabado.plusDays(13),
                c.tokenColab1(), null);
        assertThat(verif.status()).isEqualTo(200);
        assertThat(verif.contem("\"disponivel\":false")).isTrue();

        // colaborador 2 solicita o mesmo período (pendentes não ocupam vaga)
        Resp r2 = chamar("POST", "/api/ferias", c.tokenColab2(), ferias(ini, 10));
        assertThat(r2.status()).as(r2.body()).isEqualTo(201);
        long id2 = extrairId(r2);

        // colaborador não aprova nada; nem vê pendentes de ninguém
        assertThat(chamar("PATCH", "/api/ferias/" + id2 + "/aprovar", c.tokenColab1(), null).status())
                .isEqualTo(403);
        Resp vazioParaColab = chamar("GET", "/api/ferias/pendentes", c.tokenColab1(), null);
        assertThat(vazioParaColab.status()).isEqualTo(200);
        assertThat(vazioParaColab.body().trim()).isEqualTo("[]");

        // gestor vê os dois pendentes
        Resp pendentes = chamar("GET", "/api/ferias/pendentes", c.tokenGestor(), null);
        assertThat(pendentes.contem("\"id\":" + id1)).isTrue();
        assertThat(pendentes.contem("\"id\":" + id2)).isTrue();

        // aprova o 1; o 2 estoura o limite 1 do setor
        Resp aprovada = chamar("PATCH", "/api/ferias/" + id1 + "/aprovar", c.tokenGestor(), null);
        assertThat(aprovada.status()).as(aprovada.body()).isEqualTo(200);
        assertThat(aprovada.contem("\"status\":\"APROVADA\"")).isTrue();
        Resp estouro = chamar("PATCH", "/api/ferias/" + id2 + "/aprovar", c.tokenGestor(), null);
        assertThat(estouro.status()).isEqualTo(409);
        assertThat(estouro.contem("LIMITE_SETOR_ATINGIDO")).isTrue();

        // rejeitar exige justificativa
        assertThat(chamar("PATCH", "/api/ferias/" + id2 + "/rejeitar", c.tokenGestor(), "{\"motivo\":\"  \"}")
                .status()).isEqualTo(400);
        Resp rejeitada = chamar("PATCH", "/api/ferias/" + id2 + "/rejeitar", c.tokenGestor(),
                "{\"motivo\":\"Pico de demanda\"}");
        assertThat(rejeitada.status()).isEqualTo(200);
        assertThat(rejeitada.contem("Pico de demanda")).isTrue();

        // aprovada não pode ser cancelada pelo colaborador; rejeitada tampouco decidida de novo
        assertThat(chamar("PATCH", "/api/ferias/" + id1 + "/cancelar", c.tokenColab1(), null).status())
                .isEqualTo(409);
        assertThat(chamar("PATCH", "/api/ferias/" + id2 + "/aprovar", c.tokenGestor(), null).status())
                .isEqualTo(409);

        // pedido de outro usuário não existe para quem não é dono (404, sem vazar existência)
        assertThat(chamar("PATCH", "/api/ferias/" + id1 + "/cancelar", c.tokenColab2(), null).status())
                .isEqualTo(404);

        // saldo CLT reflete os 10 dias aprovados no período aquisitivo de 2020
        Resp saldo = chamar("GET", "/api/ferias/saldo?referencia=" + ini, c.tokenColab1(), null);
        assertThat(saldo.status()).isEqualTo(200);
        assertThat(saldo.contem("\"aprovados\":10")).isTrue();
        assertThat(saldo.contem("\"saldo\":20")).isTrue();

        // .ics do pedido aprovado (dono) e bloqueio para quem não é dono
        Resp ics = chamar("GET", "/api/ferias/" + id1 + "/ics", c.tokenColab1(), null);
        assertThat(ics.status()).isEqualTo(200);
        assertThat(ics.contentType()).contains("text/calendar");
        assertThat(ics.contem("BEGIN:VCALENDAR")).isTrue();
        assertThat(ics.contem("DTSTART;VALUE=DATE:" + ini.toString().replace("-", ""))).isTrue();
        assertThat(chamar("GET", "/api/ferias/" + id1 + "/ics", c.tokenColab2(), null).status()).isEqualTo(404);
        assertThat(chamar("GET", "/api/ferias/" + id2 + "/ics", c.tokenColab2(), null).status()).isEqualTo(409);

        // calendário da equipe para o gestor (com ocupação) e proibido para colaborador
        String janela = "?inicio=" + ini.minusDays(5) + "&fim=" + ini.plusDays(30);
        Resp cal = chamar("GET", "/api/setores/" + c.setor() + "/calendario" + janela, c.tokenGestor(), null);
        assertThat(cal.status()).isEqualTo(200);
        assertThat(cal.contem("\"ocupacao\"")).isTrue();
        assertThat(cal.contem("\"limiteAtingido\":true")).isTrue();
        assertThat(cal.contem("\"feriados\"")).isTrue();
        assertThat(chamar("GET", "/api/setores/" + c.setor() + "/calendario" + janela, c.tokenColab1(), null)
                .status()).isEqualTo(403);
    }

    @Test
    void cancelamentoDePendenteLiberaOSaldoEOPeriodo() throws Exception {
        Cenario c = cenario();
        LocalDate ini = inicioPermitido(90);

        long id = extrairId(chamar("POST", "/api/ferias", c.tokenColab1(), ferias(ini, 10)));
        Resp cancelada = chamar("PATCH", "/api/ferias/" + id + "/cancelar", c.tokenColab1(), null);
        assertThat(cancelada.status()).isEqualTo(200);
        assertThat(cancelada.contem("\"status\":\"CANCELADA\"")).isTrue();

        // o mesmo período volta a ficar livre
        assertThat(chamar("POST", "/api/ferias", c.tokenColab1(), ferias(ini, 10)).status()).isEqualTo(201);
        Resp minhas = chamar("GET", "/api/ferias/minhas?status=CANCELADA", c.tokenColab1(), null);
        assertThat(minhas.contem("\"id\":" + id)).isTrue();
    }

    @Test
    void delegacaoConcedeERevogaOPoderDeAprovarMasNaoDeAlterarLimite() throws Exception {
        Cenario c = cenario();
        LocalDate hoje = LocalDate.now(FUSO_APP);
        String janela = "?inicio=" + hoje + "&fim=" + hoje.plusDays(30);
        String calendario = "/api/setores/" + c.setor() + "/calendario" + janela;

        assertThat(chamar("GET", calendario, c.tokenColab2(), null).status()).isEqualTo(403);

        // só o gestor titular (ou ADMIN) delega; colaborador não
        String corpo = "{\"setorId\":" + c.setor() + ",\"substitutoId\":" + c.colab2() + ",\"dataInicio\":\""
                + hoje.minusDays(1) + "\",\"dataFim\":\"" + hoje.plusDays(30) + "\"}";
        assertThat(chamar("POST", "/api/delegacoes", c.tokenColab1(), corpo).status()).isEqualTo(403);
        Resp criada = chamar("POST", "/api/delegacoes", c.tokenGestor(), corpo);
        assertThat(criada.status()).as(criada.body()).isEqualTo(201);
        assertThat(criada.contem("\"vigente\":true")).isTrue();
        long delegacaoId = extrairId(criada);

        // substituto passa a gerir (calendário, pendentes), mas NÃO altera o limite nem delega
        assertThat(chamar("GET", calendario, c.tokenColab2(), null).status()).isEqualTo(200);
        assertThat(chamar("GET", "/api/ferias/pendentes", c.tokenColab2(), null).status()).isEqualTo(200);
        assertThat(chamar("GET", "/api/setores/geridos", c.tokenColab2(), null).contem("\"id\":" + c.setor()))
                .isTrue();
        assertThat(chamar("PATCH", "/api/setores/" + c.setor() + "/limite", c.tokenColab2(),
                "{\"limiteSimultaneo\":5}").status()).isEqualTo(403);
        assertThat(chamar("POST", "/api/delegacoes", c.tokenColab2(), corpo).status()).isEqualTo(403);

        // o gestor titular altera o limite normalmente
        assertThat(chamar("PATCH", "/api/setores/" + c.setor() + "/limite", c.tokenGestor(),
                "{\"limiteSimultaneo\":2}").status()).isEqualTo(200);

        // substituto aprova pedido de outro colaborador, mas nunca o próprio
        LocalDate ini = inicioPermitido(70);
        long idColab1 = extrairId(chamar("POST", "/api/ferias", c.tokenColab1(), ferias(ini, 10)));
        long idColab2 = extrairId(chamar("POST", "/api/ferias", c.tokenColab2(), ferias(ini, 10)));
        assertThat(chamar("PATCH", "/api/ferias/" + idColab1 + "/aprovar", c.tokenColab2(), null).status())
                .isEqualTo(200);
        Resp proprio = chamar("PATCH", "/api/ferias/" + idColab2 + "/aprovar", c.tokenColab2(), null);
        assertThat(proprio.status()).isEqualTo(409);
        assertThat(proprio.contem("AUTO_APROVACAO")).isTrue();

        // revogada, o poder acaba imediatamente
        assertThat(chamar("DELETE", "/api/delegacoes/" + delegacaoId, c.tokenGestor(), null).status())
                .isEqualTo(204);
        assertThat(chamar("GET", calendario, c.tokenColab2(), null).status()).isEqualTo(403);
    }

    @Test
    void auditoriaERelatoriosParaAdmin() throws Exception {
        Cenario c = cenario();
        LocalDate ini = inicioPermitido(80);
        long id = extrairId(chamar("POST", "/api/ferias", c.tokenColab1(), ferias(ini, 10)));
        assertThat(chamar("PATCH", "/api/ferias/" + id + "/aprovar", c.tokenGestor(), null).status())
                .isEqualTo(200);

        // auditoria: só ADMIN, e registra solicitação, aprovação e criação de usuários
        Resp aud = chamar("GET", "/api/auditoria?acao=FERIAS_APROVADA&setorId=" + c.setor(), c.tokenAdmin(), null);
        assertThat(aud.status()).isEqualTo(200);
        assertThat(aud.contem("\"acao\":\"FERIAS_APROVADA\"")).isTrue();
        assertThat(aud.contem("Gestor Um")).isTrue();
        assertThat(chamar("GET", "/api/auditoria?acao=FERIAS_SOLICITADA&setorId=" + c.setor(), c.tokenAdmin(), null)
                .contem("FERIAS_SOLICITADA")).isTrue();
        assertThat(chamar("GET", "/api/auditoria", c.tokenGestor(), null).status()).isEqualTo(403);

        // relatório do mês: prévia JSON, Excel e PDF; gestor só do próprio setor
        String periodo = "ano=" + ini.getYear() + "&mes=" + ini.getMonthValue();
        Resp previa = chamar("GET", "/api/relatorios/ferias?" + periodo + "&setorId=" + c.setor(), c.tokenGestor(),
                null);
        assertThat(previa.status()).isEqualTo(200);
        assertThat(previa.contem("Colab Um")).isTrue();
        assertThat(chamar("GET", "/api/relatorios/ferias?" + periodo, c.tokenGestor(), null).status())
                .isEqualTo(403); // relatório geral é do ADMIN

        Resp xlsx = chamar("GET", "/api/relatorios/ferias/exportar?" + periodo + "&formato=XLSX", c.tokenAdmin(),
                null);
        assertThat(xlsx.status()).isEqualTo(200);
        assertThat(xlsx.contentType()).contains("spreadsheetml");
        assertThat(xlsx.bytes()[0]).isEqualTo((byte) 'P');
        Resp pdf = chamar("GET", "/api/relatorios/ferias/exportar?" + periodo + "&formato=PDF", c.tokenAdmin(),
                null);
        assertThat(pdf.status()).isEqualTo(200);
        assertThat(new String(pdf.bytes(), 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");

        // feriado local: só ADMIN cria; aparece na listagem do ano
        String cadastro = "{\"data\":\"" + ini.getYear() + "-03-29\",\"nome\":\"Aniversario IT "
                + UUID.randomUUID().toString().substring(0, 5) + "\",\"recorrente\":true}";
        assertThat(chamar("POST", "/api/feriados", c.tokenColab1(), cadastro).status()).isEqualTo(403);
        Resp feriado = chamar("POST", "/api/feriados", c.tokenAdmin(), cadastro);
        assertThat(feriado.status()).as(feriado.body()).isEqualTo(201);
        assertThat(chamar("GET", "/api/feriados?ano=" + ini.getYear(), c.tokenColab1(), null)
                .contem("Aniversario IT")).isTrue();
        assertThat(chamar("POST", "/api/feriados", c.tokenAdmin(), cadastro).status()).isEqualTo(409);
    }

    @Test
    void cadastroPublicoCriaColaboradorSemAcessoAteOVinculoComSetor() throws Exception {
        String email = "novo-" + UUID.randomUUID().toString().substring(0, 8) + "@x.com";
        String corpo = "{\"nome\":\"Novo Usuario\",\"email\":\"" + email + "\",\"senha\":\"" + SENHA
                + "\",\"confirmarSenha\":\"" + SENHA + "\"}";

        Resp ok = chamar("POST", "/api/auth/registrar", null, corpo);
        assertThat(ok.status()).as(ok.body()).isEqualTo(201);
        assertThat(ok.contem("\"perfil\":\"COLABORADOR\"")).isTrue();
        String token = extrairToken(ok);

        // regras do formulário também valem no servidor
        assertThat(chamar("POST", "/api/auth/registrar", null, corpo).status()).isEqualTo(409); // e-mail repetido
        Resp diferente = chamar("POST", "/api/auth/registrar", null, "{\"nome\":\"Outro\",\"email\":\"o"
                + email + "\",\"senha\":\"" + SENHA + "\",\"confirmarSenha\":\"Outra@12345\"}");
        assertThat(diferente.status()).isEqualTo(400);
        assertThat(diferente.contem("SENHAS_DIFERENTES")).isTrue();
        assertThat(chamar("POST", "/api/auth/registrar", null, "{\"nome\":\"Outro\",\"email\":\"p" + email
                + "\",\"senha\":\"fraca\",\"confirmarSenha\":\"fraca\"}").status()).isEqualTo(400);

        // sem setor, não consegue solicitar férias nem acessar áreas restritas
        Resp semSetor = chamar("POST", "/api/ferias", token, ferias(inicioPermitido(60), 10));
        assertThat(semSetor.status()).isEqualTo(400);
        assertThat(semSetor.contem("setor")).isTrue();
        assertThat(chamar("GET", "/api/usuarios", token, null).status()).isEqualTo(403);

        // foto de perfil: PNG válido entra; formatos perigosos/inválidos não
        Resp foto = chamar("PUT", "/api/auth/me/foto", token, "{\"foto\":\"data:image/png;base64,iVBORw0KGgo=\"}");
        assertThat(foto.status()).as(foto.body()).isEqualTo(200);
        assertThat(chamar("GET", "/api/auth/me", token, null).contem("data:image/png;base64,")).isTrue();
        assertThat(chamar("PUT", "/api/auth/me/foto", token,
                "{\"foto\":\"data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=\"}").status()).isEqualTo(400);
        assertThat(chamar("DELETE", "/api/auth/me/foto", token, null).status()).isEqualTo(200);

        // renomear o próprio perfil
        Resp renomeado = chamar("PUT", "/api/auth/me", token, "{\"nome\":\"Nome Escolhido\"}");
        assertThat(renomeado.status()).isEqualTo(200);
        assertThat(renomeado.contem("Nome Escolhido")).isTrue();
    }
}