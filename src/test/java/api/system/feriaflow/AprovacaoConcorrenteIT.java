package api.system.feriaflow;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.FeriasService;

/**
 * Prova, contra um PostgreSQL real, que o lock pessimista do setor serializa aprovações concorrentes.
 * Também valida que as migrations Flyway e o mapeamento JPA (ddl-auto=validate) estão coerentes.
 * Requer Docker; sem Docker o teste é ignorado.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.jwt.secret=segredo-de-teste-com-mais-de-32-caracteres",
        "app.bootstrap-admin.email=",
        "app.bootstrap-admin.senha=",
        // este teste isola o LOCK do setor: sem CLT e sem rede (BrasilAPI)
        "app.clt.habilitado=false",
        "app.feriados.consultar-api=false"
})
class AprovacaoConcorrenteIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired FeriasService feriasService;
    @Autowired SetorRepository setorRepository;
    @Autowired UsuarioRepository usuarioRepository;
    @Autowired SolicitacaoFeriasRepository feriasRepository;

    private record Cenario(Setor setor, UsuarioPrincipal gestor, List<Long> pendentes, LocalDate inicio,
            LocalDate fim) {
    }

    private Cenario criarCenario(int limite, int pedidosPendentes) {
        String sufixo = UUID.randomUUID().toString().substring(0, 8);
        Setor setor = setorRepository.save(Setor.builder().nome("Setor-" + sufixo).limiteSimultaneo(limite).build());
        Usuario gestor = usuarioRepository.save(Usuario.builder().nome("Gestor").email("g" + sufixo + "@x.com")
                .senhaHash("x").perfil(Perfil.GESTOR).setor(setor).build());
        setor.setGestor(gestor);
        setorRepository.save(setor);

        LocalDate inicio = LocalDate.now().plusDays(90);
        LocalDate fim = inicio.plusDays(9);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < pedidosPendentes; i++) {
            Usuario colaborador = usuarioRepository.save(Usuario.builder().nome("Colab " + i)
                    .email("c" + i + "-" + sufixo + "@x.com").senhaHash("x").perfil(Perfil.COLABORADOR)
                    .setor(setor).build());
            ids.add(feriasRepository.save(SolicitacaoFerias.builder().usuario(colaborador).setor(setor)
                    .dataInicio(inicio).dataFim(fim).build()).getId());
        }
        UsuarioPrincipal principalGestor = new UsuarioPrincipal(gestor.getId(), gestor.getNome(), gestor.getEmail(),
                "x", Perfil.GESTOR, setor.getId(), true);
        return new Cenario(setor, principalGestor, ids, inicio, fim);
    }

    /** Dispara todas as aprovações no mesmo instante e devolve "OK" ou o código do erro de cada uma. */
    private List<String> aprovarTodasEmParalelo(Cenario c) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(c.pendentes().size());
        CountDownLatch largada = new CountDownLatch(1);
        try {
            List<Future<String>> futuros = new ArrayList<>();
            for (Long id : c.pendentes()) {
                Callable<String> tarefa = () -> {
                    largada.await();
                    try {
                        feriasService.aprovar(c.gestor(), id);
                        return "OK";
                    } catch (BusinessException e) {
                        return e.getCodigo();
                    }
                };
                futuros.add(pool.submit(tarefa));
            }
            largada.countDown();
            List<String> resultados = new ArrayList<>();
            for (Future<String> f : futuros) {
                resultados.add(f.get());
            }
            return resultados;
        } finally {
            pool.shutdownNow();
        }
    }

    private long aprovadasNoBanco(Cenario c) {
        return feriasRepository.buscarPorSetorEPeriodo(c.setor().getId(), EnumSet.of(StatusFerias.APROVADA),
                c.inicio(), c.fim()).size();
    }

    @Test
    void comLimite1SoUmaAprovacaoConcorrenteVinga() throws Exception {
        Cenario c = criarCenario(1, 6);

        List<String> resultados = aprovarTodasEmParalelo(c);

        assertThat(resultados.stream().filter("OK"::equals)).hasSize(1);
        assertThat(resultados.stream().filter("LIMITE_SETOR_ATINGIDO"::equals)).hasSize(5);
        assertThat(aprovadasNoBanco(c)).isEqualTo(1);
    }

    @Test
    void comLimite2ExatamenteDuasAprovacoesConcorrentesVingam() throws Exception {
        Cenario c = criarCenario(2, 6);

        List<String> resultados = aprovarTodasEmParalelo(c);

        assertThat(resultados.stream().filter("OK"::equals)).hasSize(2);
        assertThat(aprovadasNoBanco(c)).isEqualTo(2);
    }
}
