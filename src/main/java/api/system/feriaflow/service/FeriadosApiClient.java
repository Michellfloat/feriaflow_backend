package api.system.feriaflow.service;

import java.time.LocalDate;
import java.util.List;

/** Fonte externa de feriados nacionais (interface para permitir troca/mocks). */
public interface FeriadosApiClient {

    record FeriadoExterno(LocalDate data, String nome) {
    }

    /** LanÃ§a exceÃ§Ã£o em caso de falha de rede/formato; quem chama decide o plano B. */
    List<FeriadoExterno> buscar(int ano);
}