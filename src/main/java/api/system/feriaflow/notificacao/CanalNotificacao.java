package api.system.feriaflow.notificacao;

import java.util.List;

import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Pessoa;

/** Um meio de entrega (e-mail, webhook...). ImplementaÃ§Ãµes nunca devem propagar exceÃ§Ã£o. */
public interface CanalNotificacao {

    record Mensagem(List<Pessoa> para, String assunto, String texto) {
    }

    boolean habilitado();

    void enviar(Mensagem mensagem);
}