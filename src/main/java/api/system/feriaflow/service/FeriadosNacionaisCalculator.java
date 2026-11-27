package api.system.feriaflow.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Calcula os feriados nacionais sem depender de rede. Serve de plano B quando a BrasilAPI estÃ¡ fora do ar,
 * garantindo que a regra "nÃ£o iniciar fÃ©rias antes de feriado" continue funcionando.
 */
public final class FeriadosNacionaisCalculator {

    public record FeriadoNacional(LocalDate data, String nome) {
    }

    private FeriadosNacionaisCalculator() {
    }

    /** Domingo de PÃ¡scoa (algoritmo de Meeus/Jones/Butcher, calendÃ¡rio gregoriano). */
    public static LocalDate pascoa(int ano) {
        int a = ano % 19;
        int b = ano / 100;
        int c = ano % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int mes = (h + l - 7 * m + 114) / 31;
        int dia = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(ano, mes, dia);
    }

    public static List<FeriadoNacional> doAno(int ano) {
        LocalDate pascoa = pascoa(ano);
        List<FeriadoNacional> lista = new ArrayList<>(List.of(
                new FeriadoNacional(LocalDate.of(ano, 1, 1), "ConfraternizaÃ§Ã£o Universal"),
                new FeriadoNacional(pascoa.minusDays(47), "Carnaval"),
                new FeriadoNacional(pascoa.minusDays(2), "Sexta-feira Santa"),
                new FeriadoNacional(pascoa, "PÃ¡scoa"),
                new FeriadoNacional(LocalDate.of(ano, 4, 21), "Tiradentes"),
                new FeriadoNacional(LocalDate.of(ano, 5, 1), "Dia do Trabalho"),
                new FeriadoNacional(pascoa.plusDays(60), "Corpus Christi"),
                new FeriadoNacional(LocalDate.of(ano, 9, 7), "IndependÃªncia do Brasil"),
                new FeriadoNacional(LocalDate.of(ano, 10, 12), "Nossa Senhora Aparecida"),
                new FeriadoNacional(LocalDate.of(ano, 11, 2), "Finados"),
                new FeriadoNacional(LocalDate.of(ano, 11, 15), "ProclamaÃ§Ã£o da RepÃºblica"),
                new FeriadoNacional(LocalDate.of(ano, 12, 25), "Natal")));
        if (ano >= 2024) {
            lista.add(new FeriadoNacional(LocalDate.of(ano, 11, 20), "Dia Nacional de Zumbi e da ConsciÃªncia Negra"));
        }
        lista.sort(Comparator.comparing(FeriadoNacional::data));
        return lista;
    }
}