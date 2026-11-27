package api.system.feriaflow.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Gera arquivos iCalendar (RFC 5545) com eventos de dia inteiro, importÃ¡veis no Google Calendar/Outlook/Apple. */
public final class IcsBuilder {

    public record Evento(String uid, String resumo, String descricao, java.time.LocalDate inicio,
            java.time.LocalDate fimInclusivo) {
    }

    private static final String CRLF = "\r\n";
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter DATA_HORA_UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC);

    private IcsBuilder() {
    }

    public static String construir(String nomeCalendario, List<Evento> eventos, Instant agora) {
        StringBuilder sb = new StringBuilder();
        linha(sb, "BEGIN:VCALENDAR");
        linha(sb, "VERSION:2.0");
        linha(sb, "PRODID:-//FeriaFlow//Gestao de Ferias//PT-BR");
        linha(sb, "CALSCALE:GREGORIAN");
        linha(sb, "METHOD:PUBLISH");
        linha(sb, "X-WR-CALNAME:" + escapar(nomeCalendario));
        for (Evento e : eventos) {
            linha(sb, "BEGIN:VEVENT");
            linha(sb, "UID:" + e.uid());
            linha(sb, "DTSTAMP:" + DATA_HORA_UTC.format(agora));
            linha(sb, "DTSTART;VALUE=DATE:" + DATA.format(e.inicio()));
            // Em eventos de dia inteiro o DTEND Ã© EXCLUSIVO: o Ãºltimo dia de fÃ©rias + 1
            linha(sb, "DTEND;VALUE=DATE:" + DATA.format(e.fimInclusivo().plusDays(1)));
            linha(sb, "SUMMARY:" + escapar(e.resumo()));
            if (e.descricao() != null && !e.descricao().isBlank()) {
                linha(sb, "DESCRIPTION:" + escapar(e.descricao()));
            }
            linha(sb, "TRANSP:OPAQUE");
            linha(sb, "STATUS:CONFIRMED");
            linha(sb, "END:VEVENT");
        }
        linha(sb, "END:VCALENDAR");
        return sb.toString();
    }

    static String escapar(String texto) {
        return texto.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n");
    }

    /** Linhas de conteÃºdo nÃ£o podem passar de 75 octetos: o excedente continua na linha seguinte iniciada por espaÃ§o. */
    private static void linha(StringBuilder sb, String conteudo) {
        int octetos = 0;
        int limite = 75;
        for (int i = 0; i < conteudo.length();) {
            int cp = conteudo.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            int tam = ch.getBytes(StandardCharsets.UTF_8).length;
            if (octetos + tam > limite) {
                sb.append(CRLF).append(' ');
                octetos = 1;
                limite = 75;
            }
            sb.append(ch);
            octetos += tam;
            i += Character.charCount(cp);
        }
        sb.append(CRLF);
    }
}