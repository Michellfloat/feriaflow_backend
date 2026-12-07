package api.system.feriaflow;

import api.system.feriaflow.config.AppProperties;

/** Variações de {@link AppProperties#padrao()} para os testes (records são imutáveis). */
public final class PropsTeste {

    private PropsTeste() {
    }

    private static AppProperties com(AppProperties p, AppProperties.Clt clt, AppProperties.RegistroPublico reg,
            AppProperties.Feriados fer, AppProperties.Notificacoes not) {
        return new AppProperties(p.jwt(), p.refresh(), p.cors(), p.ferias(), p.bootstrapAdmin(), clt, reg, fer, not,
                p.frontendUrl(), p.timezone());
    }

    public static AppProperties comClt(boolean habilitado) {
        AppProperties p = AppProperties.padrao();
        return com(p, new AppProperties.Clt(habilitado), p.registroPublico(), p.feriados(), p.notificacoes());
    }

    public static AppProperties comRegistroPublico(boolean habilitado) {
        AppProperties p = AppProperties.padrao();
        return com(p, p.clt(), new AppProperties.RegistroPublico(habilitado), p.feriados(), p.notificacoes());
    }

    public static AppProperties comConsultaDeFeriados(boolean consultarApi) {
        AppProperties p = AppProperties.padrao();
        return com(p, p.clt(), p.registroPublico(),
                new AppProperties.Feriados(consultarApi, p.feriados().brasilApiUrl()), p.notificacoes());
    }

    public static AppProperties comNotificacoes(boolean habilitado) {
        AppProperties p = AppProperties.padrao();
        return com(p, p.clt(), p.registroPublico(), p.feriados(),
                new AppProperties.Notificacoes(habilitado, p.notificacoes().email(), p.notificacoes().webhook()));
    }
}