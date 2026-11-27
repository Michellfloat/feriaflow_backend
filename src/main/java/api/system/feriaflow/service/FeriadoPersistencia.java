package api.system.feriaflow.service;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import api.system.feriaflow.model.Feriado;
import api.system.feriaflow.model.enums.OrigemFeriado;
import api.system.feriaflow.repository.FeriadoRepository;
import api.system.feriaflow.service.FeriadosApiClient.FeriadoExterno;

/**
 * Grava o cache de feriados nacionais em transaÃ§Ã£o PRÃ“PRIA: uma corrida (duas requisiÃ§Ãµes sincronizando o mesmo
 * ano) pode falhar aqui sem derrubar a transaÃ§Ã£o de fÃ©rias que a chamou.
 */
@Component
public class FeriadoPersistencia {

    private final FeriadoRepository repository;

    public FeriadoPersistencia(FeriadoRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void salvarNacionais(List<FeriadoExterno> feriados) {
        List<Feriado> novos = feriados.stream()
                .filter(f -> !repository.existsByDataAndNomeIgnoreCaseAndOrigem(f.data(), f.nome(),
                        OrigemFeriado.NACIONAL))
                .<Feriado>map(f -> Feriado.builder().data(f.data()).nome(f.nome()).origem(OrigemFeriado.NACIONAL).build())
                .toList();
        repository.saveAll(novos);
    }
}