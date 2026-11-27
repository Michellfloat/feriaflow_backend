package api.system.feriaflow.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import api.system.feriaflow.service.IcsBuilder.Evento;

class IcsBuilderTest {

    private static final Instant AGORA = Instant.parse("2026-11-24T12:00:00Z");

    private static Evento evento(String resumo, String descricao) {
        return new Evento("ferias-1@feriaflow", resumo, descricao, LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 10));
    }

    @Test
    void estruturaBasicaDoCalendario() {
        String ics = IcsBuilder.construir("Minhas fÃ©rias", List.of(evento("FÃ©rias", null)), AGORA);

        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n");
        assertThat(ics).contains("VERSION:2.0\r\n", "BEGIN:VEVENT\r\n", "END:VEVENT\r\n",
                "UID:ferias-1@feriaflow\r\n", "DTSTAMP:20261124T120000Z\r\n");
    }

    @Test
    void eventoDeDiaInteiroComFimExclusivo() {
        String ics = IcsBuilder.construir("c", List.of(evento("FÃ©rias", null)), AGORA);

        assertThat(ics).contains("DTSTART;VALUE=DATE:20261201\r\n");
        assertThat(ics).contains("DTEND;VALUE=DATE:20261211\r\n"); // Ãºltimo dia (10) + 1
    }

    @Test
    void escapaVirgulaPontoEVirgulaEQuebraDeLinha() {
        String ics = IcsBuilder.construir("FÃ©rias, TI; 2026", List.of(evento("Ana, da TI", "Gil;\nBoa viagem")), AGORA);

        assertThat(ics).contains("X-WR-CALNAME:FÃ©rias\\, TI\\; 2026");
        assertThat(ics).contains("SUMMARY:Ana\\, da TI");
        assertThat(ics).contains("DESCRIPTION:Gil\\;\\nBoa viagem");
    }

    @Test
    void nenhumaLinhaPassaDe75OctetosInclusiveComAcentos() {
        String ics = IcsBuilder.construir("c", List.of(evento("Ã©".repeat(100), "x".repeat(300))), AGORA);

        for (String linha : ics.split("\r\n")) {
            assertThat(linha.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
            assertThat(linha).doesNotContain("\uFFFD");
        }
        assertThat(ics).contains("\r\n ");
    }

    @Test
    void semEventosGeraCalendarioVazioValido() {
        String ics = IcsBuilder.construir("Vazio", List.of(), AGORA);
        assertThat(ics).doesNotContain("BEGIN:VEVENT");
        assertThat(ics).endsWith("END:VCALENDAR\r\n");
    }
}