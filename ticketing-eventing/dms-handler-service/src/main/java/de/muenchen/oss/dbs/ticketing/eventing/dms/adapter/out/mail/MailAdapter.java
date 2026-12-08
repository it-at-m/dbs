package de.muenchen.oss.dbs.ticketing.eventing.dms.adapter.out.mail;

import de.muenchen.oss.dbs.ticketing.eventing.dms.application.port.out.SendMailOutPort;
import de.muenchen.oss.dbs.ticketing.eventing.dms.domain.model.MailMessage;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class MailAdapter implements SendMailOutPort {
    private final JavaMailSender mailSender;
    private final MailProperties mailProperties;

    @Override
    public void sendMail(final MailMessage mailMessage) {
        log.debug("Sending mail {}", mailMessage);
        final MimeMessage mimeMessage = mailSender.createMimeMessage();
        try {
            final MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, MimeMessageHelper.MULTIPART_MODE_MIXED);
            helper.setFrom(mailProperties.getFromAddress());
            helper.setTo(mailMessage.recipient());
            helper.setSubject(mailMessage.subject());
            helper.setText(mailMessage.body(), true);
            mailSender.send(mimeMessage);
            log.info("Sent mail '{}' to {}", mailMessage.subject(), mailMessage.recipient());
        } catch (final MessagingException e) {
            throw new RuntimeException(e);
        }
    }
}
