package api.system.feriaflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import api.system.feriaflow.config.DataInitializer;
import api.system.feriaflow.dto.request.SolicitarFeriasRequestDTO;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.Setor;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.Perfil;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.SetorRepository;
import api.system.feriaflow.repository.UsuarioRepository;
import api.system.feriaflow.security.UsuarioPrincipal;
import api.system.feriaflow.service.FeriadosNacionaisCalculator;
import api.system.feriaflow.service.FeriasService;
import api.system.feriaflow.service.RegrasClt;

/**
 * O seed de teste contra um PostgreSQL de verdade: cria 3 usuários por perfil, vincula os gestores, é
 * idempotente e os usuários criados conseguem de fato exercer as regras (CLT, aprovação pelo gestor do setor).
 * Requer Docker; sem Docker o teste é ignorado.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.jwt.secret=segredo-de-teste-com-mais-de-32-caracteres",
        "app.bootstrap-admin.email=",
        "app.bootstrap-admin.senha=",
        "app.seed.habilitado=true",
        "app.seed.senha=Ferias@2026",
        "app.clt.habilitado=true",
        "app.feriados.consultar-api=false",
        "app.notificacoes.habilitado=false"
})
class DataInitializerIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    private static final String SENHA = "Ferias@2026";

    @Autowired DataInitializer dataInitializer;
    @Autowired UsuarioRepository usuarioRepository;
    @Autowired SetorRepository setorRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired FeriasService feriasService;

    private Usuario usuario(String email) {
        return usuarioRepository.findByEmailComSetor(email).orElseThrow(() -> new AssertionError("ausente: " + email));
    }

    private UsuarioPrincipal principal(Usuario u) {
        return new UsuarioPrincipal(u.getId(), u.getNome(), u.getEmail(), u.getSenhaHash(), u.getPerfil(),
                u.getSetor() != null ? u.getSetor().getId() : null, true);
    }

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

    @Test
    void criaTresUsuariosPorPerfilComSenhaForteEmHash() {
        List<String> emails = List.of("helena.admin", "ricardo.admin", "paula.admin", "gustavo.gestor",
                "marina.gestor", "carlos.gestor", "ana.colaboradora", "bruno.colaborador", "camila.colaboradora");

        for (String prefixo : emails) {
            Usuario u = usuario(prefixo + "@feriaflow.local");
            assertThat(u.getAtivo()).isTrue();
            assertThat(u.getDataAdmissao()).isNotNull();
            assertThat(u.getSenhaHash()).isNotEqualTo(SENHA);
            assertThat(passwordEncoder.matches(SENHA, u.getSenhaHash())).isTrue();
        }
        assertThat(emails.stream().map(e -> usuario(e + "@feriaflow.local").getPerfil()).toList())
                .containsExactly(Perfil.ADMIN, Perfil.ADMIN, Perfil.ADMIN, Perfil.GESTOR, Perfil.GESTOR,
                        Perfil.GESTOR, Perfil.COLABORADOR, Perfil.COLABORADOR, Perfil.COLABORADOR);
    }

    @Test
    void cadaGestorEhOTitularDoSeuSetor() {
        for (String[] par : new String[][] { { "gustavo.gestor", "Tecnologia" }, { "marina.gestor", "Financeiro" },
                { "carlos.gestor", "Operações" } }) {
            Usuario gestor = usuario(par[0] + "@feriaflow.local");
            Setor setor = setorRepository.findByNomeIgnoreCase(par[1]).orElseThrow();
            assertThat(gestor.getSetor().getId()).isEqualTo(setor.getId());
            assertThat(setorRepository.existsByIdAndGestorId(setor.getId(), gestor.getId())).isTrue();
        }
        // Recursos Humanos fica sem gestor de propósito (só ADMIN decide)
        Setor rh = setorRepository.findByIdComGestor(
                setorRepository.findByNomeIgnoreCase("Recursos Humanos").orElseThrow().getId()).orElseThrow();
        assertThat(rh.getGestor()).isNull();
    }

    @Test
    void rodarDeNovoNaoDuplicaNada() {
        long usuariosAntes = usuarioRepository.count();
        long setoresAntes = setorRepository.count();

        dataInitializer.run(null);
        dataInitializer.run(null);

        assertThat(usuarioRepository.count()).isEqualTo(usuariosAntes);
        assertThat(setorRepository.count()).isEqualTo(setoresAntes);
    }

    @Test
    void cenariosDaCltFuncionamComOsUsuariosDeTeste() {
        // Camila (menos de 12 meses de casa) ainda não pode pedir férias
        Usuario camila = usuario("camila.colaboradora@feriaflow.local");
        assertThatThrownBy(() -> feriasService.solicitar(principal(camila),
                new SolicitarFeriasRequestDTO(inicioPermitido(60), inicioPermitido(60).plusDays(9))))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCodigo()).isEqualTo("PERIODO_AQUISITIVO_INCOMPLETO"));

        // Ana pede; o gestor da Tecnologia aprova; a aprovação vira APROVADA
        Usuario ana = usuario("ana.colaboradora@feriaflow.local");
        LocalDate inicio = inicioPermitido(90);
        var pedido = feriasService.solicitar(principal(ana), new SolicitarFeriasRequestDTO(inicio, inicio.plusDays(9)));
        assertThat(pedido.status()).isEqualTo(StatusFerias.PENDENTE);

        Usuario gustavo = usuario("gustavo.gestor@feriaflow.local");
        assertThat(feriasService.aprovar(principal(gustavo), pedido.id()).status()).isEqualTo(StatusFerias.APROVADA);

        // o gestor do FINANCEIRO não decide pedidos da Tecnologia
        Usuario marina = usuario("marina.gestor@feriaflow.local");
        LocalDate outro = inicioPermitido(150);
        var pedido2 = feriasService.solicitar(principal(ana), new SolicitarFeriasRequestDTO(outro, outro.plusDays(13))); // 10 + 14 dias: um período >= 14 (CLT)
        assertThatThrownBy(() -> feriasService.aprovar(principal(marina), pedido2.id()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);

        Optional<Usuario> helena = usuarioRepository.findByEmailComSetor("helena.admin@feriaflow.local");
        assertThat(helena).isPresent();
    }
}