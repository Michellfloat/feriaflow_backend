package api.system.feriaflow.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EncerramentoRodizioScheduler {

    private final EncerramentoRodizioService service;
    private final boolean habilitado;

    public EncerramentoRodizioScheduler(EncerramentoRodizioService service,
            @Value("${app.rodizio.encerramento-automatico.habilitado:true}") boolean habilitado) {
        this.service = service;
        this.habilitado = habilitado;
    }

    @Scheduled(cron = "${app.rodizio.encerramento-cron:0 15 0 * * *}",
            zone = "${app.rodizio.encerramento-zone:America/Sao_Paulo}")
    public void executar() {
        if (!habilitado) {
            return;
        }
        service.concluirEncerradas();
    }
}