package api.system.feriaflow.notificacao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import api.system.feriaflow.config.AppProperties;
import api.system.feriaflow.notificacao.FeriasNotificacaoEvento.Pessoa;

@Component
public class EmailCanal implements CanalNotificacao {

    private static final Logger log = LoggerFactory.getLogger(EmailCanal.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final AppProperties props;

    public EmailCanal(ObjectProvider<JavaMailSender> mailSender, AppProperties props) {
        this.mailSender = mailSender;
        this.props = props;
    }

    @Override
    public boolean habilitado() {
        return props.notificacoes().email().habilitado() && mailSender.getIfAvailable() != null;
    }

    @Override
    public void enviar(Mensagem mensagem) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            return;
        }
        for (Pessoa pessoa : mensagem.para()) {
            if (pessoa.email() == null || pessoa.email().isBlank()) {
                continue;
            }
            try {
                SimpleMailMessage mail = new SimpleMailMessage();
                mail.setFrom(props.notificacoes().email().remetente());
                mail.setTo(pessoa.email());
                mail.setSubject(mensagem.assunto());
                mail.setText("OlÃ¡, " + pessoa.nome() + "!\n\n" + mensagem.texto());
                sender.send(mail);
            } catch (Exception e) {
                log.warn("Falha ao enviar e-mail para {}: {}", pessoa.email(), e.getMessage());
            }
        }
    }
}