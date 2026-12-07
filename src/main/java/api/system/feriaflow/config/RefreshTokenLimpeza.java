package api.system.feriaflow.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import api.system.feriaflow.service.RefreshTokenService;

/** Apaga, de madrugada, os refresh tokens vencidos (a tabela nÃ£o cresce para sempre). */
@Component
@EnableScheduling
public class RefreshTokenLimpeza {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenLimpeza.class);

    private final RefreshTokenService service;

    public RefreshTokenLimpeza(RefreshTokenService service) {
        this.service = service;
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void limpar() {
        int apagados = service.limparExpirados();
        if (apagados > 0) {
            log.info("Refresh tokens vencidos removidos: {}", apagados);
        }
    }
}