package api.system.feriaflow.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO;
import api.system.feriaflow.dto.response.SaldoFeriasResponseDTO.PeriodoSaldo;
import api.system.feriaflow.exception.BusinessException;
import api.system.feriaflow.model.SolicitacaoFerias;
import api.system.feriaflow.model.Usuario;
import api.system.feriaflow.model.enums.StatusFerias;
import api.system.feriaflow.repository.SolicitacaoFeriasRepository;
import api.system.feriaflow.service.RegrasClt.PeriodoAquisitivo;
import api.system.feriaflow.service.RegrasClt.Violacao;

/** Aplica as regras CLT (puras, em {@link RegrasClt}) aos dados reais do colaborador. */
@Service
public class RegrasCltService {

    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<StatusFerias> ATIVAS = EnumSet.of(StatusFerias.PENDENTE, StatusFerias.APROVADA);

    private final SolicitacaoFeriasRepository feriasRepository;
    private final AppProperties props;

    public RegrasCltService(SolicitacaoFeriasRepository feriasRepository, AppProperties props) {
        this.feriasRepository = feriasRepository;
        this.props = props;
    }

    /**
     * Valida o pedido e devolve o inÃ­cio do perÃ­odo aquisitivo em que os dias serÃ£o debitados
     * (nulo quando a validaÃ§Ã£o CLT estÃ¡ desligada). Chamar com o lock do setor jÃ¡ adquirido, para que
     * pedidos simultÃ¢neos do mesmo colaborador nÃ£o furem o saldo.
     *
     * @param feriadosProximos feriados de [inicio, inicio+2], consultados ANTES do lock.
     */
    @Transactional(readOnly = true)
    public LocalDate validar(Usuario usuario, LocalDate inicio, LocalDate fim, Set<LocalDate> feriadosProximos) {
        if (!props.clt().habilitado()) {
            return null;
        }
        LocalDate admissao = usuario.getDataAdmissao();
        if (admissao == null) {
            throw BusinessException.conflito("DATA_ADMISSAO_AUSENTE",
                    "Sua data de admissÃ£o nÃ£o estÃ¡ cadastrada. Procure o RH para poder solicitar fÃ©rias.");
        }
        int dias = (int) (ChronoUnit.DAYS.between(inicio, fim) + 1);

        List<PeriodoAquisitivo> completos = RegrasClt.periodosCompletos(admissao, inicio);
        if (completos.isEmpty()) {
            throw BusinessException.conflito("PERIODO_AQUISITIVO_INCOMPLETO",
                    "VocÃª ainda nÃ£o completou 12 meses de trabalho. As fÃ©rias sÃ³ podem comeÃ§ar a partir de "
                            + RegrasClt.primeiraDataPermitida(admissao).format(DATA_BR) + ".");
        }

        Map<LocalDate, List<Integer>> diasPorPeriodo = diasPorPeriodo(usuario.getId());
        Map<LocalDate, Integer> usadoPorPeriodo = new HashMap<>();
        diasPorPeriodo.forEach((p, lista) -> usadoPorPeriodo.put(p, lista.stream().mapToInt(Integer::intValue).sum()));

        PeriodoAquisitivo periodo = RegrasClt.primeiroComSaldo(completos, usadoPorPeriodo, dias)
                .orElseThrow(() -> {
                    int maiorSaldo = completos.stream()
                            .mapToInt(p -> RegrasClt.DIAS_POR_PERIODO - usadoPorPeriodo.getOrDefault(p.inicio(), 0))
                            .max().orElse(0);
                    return BusinessException.conflito("SALDO_INSUFICIENTE", "Saldo insuficiente: vocÃª solicitou "
                            + dias + " dia(s), mas o maior saldo disponÃ­vel em um perÃ­odo aquisitivo Ã© de "
                            + maiorSaldo + " dia(s).");
                });

        List<Integer> existentes = diasPorPeriodo.getOrDefault(periodo.inicio(), List.of());
        Optional<Violacao> violacao = RegrasClt.validarFracionamento(existentes, dias);
        if (violacao.isEmpty()) {
            violacao = RegrasClt.validarInicio(inicio, feriadosProximos);
        }
        violacao.ifPresent(v -> {
            throw BusinessException.conflito(v.codigo(), v.mensagem());
        });
        return periodo.inicio();
    }

    @Transactional(readOnly = true)
    public SaldoFeriasResponseDTO saldo(Usuario usuario, LocalDate referencia) {
        if (!props.clt().habilitado()) {
            return new SaldoFeriasResponseDTO(false, usuario.getDataAdmissao(), referencia, null, List.of());
        }
        LocalDate admissao = usuario.getDataAdmissao();
        if (admissao == null) {
            return new SaldoFeriasResponseDTO(true, null, referencia, null, List.of());
        }
        // "completo na data" = tÃ©rmino atÃ© a vÃ©spera da referÃªncia
        List<PeriodoAquisitivo> completos = RegrasClt.periodosCompletos(admissao, referencia.plusDays(1));

        Map<LocalDate, int[]> acumulado = new HashMap<>(); // [aprovados, pendentes, fracoes]
        for (SolicitacaoFerias f : feriasRepository.findAtivasComPeriodo(usuario.getId(), ATIVAS)) {
            int[] a = acumulado.computeIfAbsent(f.getPeriodoAquisitivoInicio(), k -> new int[3]);
            int dias = (int) f.totalDias();
            if (f.getStatus() == StatusFerias.APROVADA) {
                a[0] += dias;
            } else {
                a[1] += dias;
            }
            a[2]++;
        }
        List<PeriodoSaldo> periodos = new ArrayList<>();
        for (PeriodoAquisitivo p : completos) {
            int[] a = acumulado.getOrDefault(p.inicio(), new int[3]);
            int saldo = RegrasClt.DIAS_POR_PERIODO - a[0] - a[1];
            periodos.add(new PeriodoSaldo(p.inicio(), p.fim(), p.concessivoFim(), RegrasClt.DIAS_POR_PERIODO, a[0],
                    a[1], saldo, a[2], saldo > 0 && p.concessivoFim().isBefore(referencia)));
        }
        return new SaldoFeriasResponseDTO(true, admissao, referencia, RegrasClt.primeiraDataPermitida(admissao),
                periodos);
    }

    private Map<LocalDate, List<Integer>> diasPorPeriodo(Long usuarioId) {
        Map<LocalDate, List<Integer>> mapa = new HashMap<>();
        for (SolicitacaoFerias f : feriasRepository.findAtivasComPeriodo(usuarioId, ATIVAS)) {
            mapa.computeIfAbsent(f.getPeriodoAquisitivoInicio(), k -> new ArrayList<>()).add((int) f.totalDias());
        }
        return mapa;
    }
}