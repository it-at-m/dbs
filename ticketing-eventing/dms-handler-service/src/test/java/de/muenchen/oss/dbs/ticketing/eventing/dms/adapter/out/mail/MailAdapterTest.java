package de.muenchen.oss.dbs.ticketing.eventing.dms.adapter.out.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.muenchen.oss.dbs.ticketing.eventing.dms.domain.model.MailMessage;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.IOException;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;

class MailAdapterTest {

    private JavaMailSender mailSender;
    private MimeMessage mimeMessage;
    private MailAdapter mailAdapter;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        final MailProperties mailProperties = new MailProperties();
        mailProperties.setFromAddress("sender@example.org");
        mailAdapter = new MailAdapter(mailSender, mailProperties);
    }

    @Test
    void sendMail_whenValidMailMessage() throws MessagingException, IOException {
        final MailMessage mailMessage = new MailMessage("recipient@example.org", "Test subject", "<p>Test body</p>");

        mailAdapter.sendMail(mailMessage);

        verify(mailSender).send(mimeMessage);
        mimeMessage.saveChanges();
        assertThat(mimeMessage.getFrom()).containsExactly(new InternetAddress("sender@example.org"));
        assertThat(mimeMessage.getRecipients(Message.RecipientType.TO)).containsExactly(new InternetAddress(mailMessage.recipient()));
        assertThat(mimeMessage.getSubject()).isEqualTo(mailMessage.subject());
        assertThat(mimeMessage.isMimeType("multipart/mixed")).isTrue();

        final MimeMultipart content = (MimeMultipart) mimeMessage.getContent();
        assertThat(content.getCount()).isEqualTo(1);
        assertThat(content.getBodyPart(0).isMimeType("text/html")).isTrue();
        assertThat(content.getBodyPart(0).getContent()).isEqualTo(mailMessage.body());
    }

    @Test
    void throwRuntimeException_whenMessagingException() {
        final MailMessage mailMessage = new MailMessage("invalid@@example.org", "Test subject", "<p>Test body</p>");

        assertThatThrownBy(() -> mailAdapter.sendMail(mailMessage))
                .isExactlyInstanceOf(RuntimeException.class)
                .hasCauseInstanceOf(MessagingException.class);

        verify(mailSender, never()).send(mimeMessage);
    }
}
