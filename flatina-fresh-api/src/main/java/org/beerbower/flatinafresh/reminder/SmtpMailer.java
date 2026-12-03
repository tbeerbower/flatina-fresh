package org.beerbower.flatinafresh.reminder;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Sends through the SMTP server in the spring.mail.* settings; off until MAIL_USERNAME is set. */
@Component
public class SmtpMailer implements Mailer {
    private final ObjectProvider<JavaMailSender> sender;
    private final String username;
    private final String from;

    public SmtpMailer(ObjectProvider<JavaMailSender> sender,
                      @Value("${spring.mail.username:}") String username,
                      @Value("${app.mail.from:}") String from) {
        this.sender = sender;
        this.username = username;
        this.from = StringUtils.hasText(from) ? from : username;
    }

    @Override
    public boolean enabled() {
        return StringUtils.hasText(username) && sender.getIfAvailable() != null;
    }

    @Override
    public void send(String to, String subject, String text) {
        if (!enabled()) {
            throw new IllegalStateException("Email isn't set up on the server");
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("Flatina Fresh <" + from + ">");
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        sender.getObject().send(message);
    }
}
