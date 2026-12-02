package de.muenchen.oss.dbs.ticketing.eventing.dms.domain.model;

public record MailMessage(
        String recipient,
        String subject,
        String body) {
}
