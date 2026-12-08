package de.muenchen.oss.dbs.ticketing.eventing.dms.application.port.out;

import de.muenchen.oss.dbs.ticketing.eventing.dms.domain.model.MailMessage;

public interface SendMailOutPort {
    void sendMail(MailMessage mailMessage);
}
