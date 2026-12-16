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
        if (mailSender.getIfAvailable() == null) {
            return;
        }
        for (Pessoa pessoa : mensagem.para()) {
            if (pessoa.email() == null || pessoa.email().isBlank()) {
                continue;
            }
            enviarDireto(pessoa.email(), pessoa.nome(), mensagem.assunto(), mensagem.texto());
        }
    }

    /** Envia e-mail transacional (ex.: recuperação de senha) sempre que o JavaMailSender estiver configurado. */
    public boolean enviarDireto(String email, String nome, String assunto, String texto) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || email == null || email.isBlank()) {
            return false;
        }
        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setFrom(props.notificacoes().email().remetente());
            mail.setTo(email);
            mail.setSubject(assunto);
            mail.setText("Olá, " + (nome != null && !nome.isBlank() ? nome : "colaborador(a)") + "!\n\n" + texto);
            sender.send(mail);
            return true;
        } catch (Exception e) {
            log.warn("Falha ao enviar e-mail para {}: {}", email, e.getMessage());
            return false;
        }
    }
}