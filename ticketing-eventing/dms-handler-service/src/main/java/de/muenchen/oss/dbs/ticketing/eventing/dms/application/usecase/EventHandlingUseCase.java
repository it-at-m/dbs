package de.muenchen.oss.dbs.ticketing.eventing.dms.application.usecase;

import de.muenchen.oss.dbs.ticketing.eai.client.model.ArticleAttachment;
import de.muenchen.oss.dbs.ticketing.eai.client.model.ArticleInternal;
import de.muenchen.oss.dbs.ticketing.eai.client.model.CreateArticleDTOV2;
import de.muenchen.oss.dbs.ticketing.eai.client.model.TicketHistory;
import de.muenchen.oss.dbs.ticketing.eai.client.model.TicketInternal;
import de.muenchen.oss.dbs.ticketing.eai.client.model.UpdateTicketDTOV2;
import de.muenchen.oss.dbs.ticketing.eai.client.model.User;
import de.muenchen.oss.dbs.ticketing.eventing.dms.application.port.out.DmsOutPort;
import de.muenchen.oss.dbs.ticketing.eventing.dms.application.port.out.HtmlGenerationOutPort;
import de.muenchen.oss.dbs.ticketing.eventing.dms.application.port.out.SendMailOutPort;
import de.muenchen.oss.dbs.ticketing.eventing.dms.config.DmsHandlerProperties;
import de.muenchen.oss.dbs.ticketing.eventing.dms.domain.exception.DmsException;
import de.muenchen.oss.dbs.ticketing.eventing.dms.domain.model.DmsContentObjectInfo;
import de.muenchen.oss.dbs.ticketing.eventing.dms.domain.model.DmsContentObjectRequest;
import de.muenchen.oss.dbs.ticketing.eventing.dms.domain.model.DmsTarget;
import de.muenchen.oss.dbs.ticketing.eventing.dms.domain.model.MailMessage;
import de.muenchen.oss.dbs.ticketing.eventing.handlercore.application.port.in.EventHandlerInPort;
import de.muenchen.oss.dbs.ticketing.eventing.handlercore.application.port.out.TicketingOutPort;
import de.muenchen.oss.dbs.ticketing.eventing.handlercore.domain.model.Event;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class EventHandlingUseCase implements EventHandlerInPort {

    private static final String STATE_CLOSED = "closed";
    private static final String ALLOWED_MAIL_ADDRESS = "@muenchen.de";

    private static final String HISTORY_FILEEXTENSION = "html";
    private static final String COMMUNICATION_FILEEXTENSION = "html";

    private final DmsHandlerProperties dmsHandlerProperties;
    private final DmsOutPort dmsOutPort;
    private final HtmlGenerationOutPort htmlGenerationOutPort;
    private final SendMailOutPort sendMailOutPort;
    private final TicketingOutPort ticketingOutPort;

    @Override
    @SuppressWarnings({ "PMD.CyclomaticComplexity", "PMD.ExceptionAsFlowControl", "PMD.CognitiveComplexity" })
    public void handleEvent(final Event event) {
        // check if should handle event
        if (!isRelevantEvent(event)) {
            log.debug("Event not relevant");
            return;
        }

        log.info("Handling event");
        try {
            // find event ticket
            final TicketInternal ticket = ticketingOutPort.getTicket(event.ticket());

            //check if the ticket contains all relevant data
            if (!ticketMeetsRequirements(ticket)) {
                log.debug("Ticket not relevant");
                return;
            }

            final DmsTarget dmsTarget = new DmsTarget(
                    ticket.getEakteCooTarget(),
                    ticket.getEakteUserlogin(),
                    ticket.getEakteJoboe(),
                    ticket.getEakteJobposition());

            final List<ArticleInternal> articles = ticket.getArticles();

            if (articles == null || articles.isEmpty()) {
                log.debug("Articles empty");
                return;
            }

            final List<DmsContentObjectInfo> dmsContentObjectInfos;

            try {
                dmsContentObjectInfos = dmsOutPort.getIncomingContentObjects(dmsTarget);
            } catch (DmsException e) {
                if (dmsHandlerProperties.getActionCooTargetChanged().equals(event.action())) {
                    //coo not of incoming
                    sendMailToLastUpdater(ticket, dmsHandlerProperties.getCooNotOfIncomingMailSubject(),
                            dmsHandlerProperties.getCooNotOfIncomingMailBody().formatted(ticket.getNumber(), ticket.getEakteCooTarget(), e.getDmsError()));
                } else {
                    //other communication error to eAkte
                    sendMail(dmsHandlerProperties.getSendErrorsToMail(), dmsHandlerProperties.getEAkteCommunicationErrorSubject(),
                            dmsHandlerProperties.getEAkteCommuniationSubjectBody().formatted(ticket.getNumber(), ticket.getEakteCooTarget(), e.getDmsError()));
                }
                throw e;
            }

            if (!isPresent(ticket.getEakteWiederaufsetzpunkt())
                    && !dmsContentObjectInfos.isEmpty()
                    && getContentObject(dmsContentObjectInfos, dmsHandlerProperties.getHistoryFilename(), HISTORY_FILEEXTENSION) != null) {
                log.debug("Incoming is already in use");

                final UpdateTicketDTOV2 updateTicketDTO = new UpdateTicketDTOV2();
                updateTicketDTO.setId(ticket.getId());
                updateTicketDTO.setEakteCooTarget("");

                ticketingOutPort.updateTicket(updateTicketDTO, null);

                sendMailToLastUpdater(ticket, dmsHandlerProperties.getCooAlreadyInUseMailSubject(),
                        dmsHandlerProperties.getCooAlreadyInUseMailBody().formatted(ticket.getNumber(), ticket.getEakteCooTarget()));

                return;
            }

            final List<DmsContentObjectRequest> attachmentsContentObjects = processTicketHistoryAndCommunication(ticket, articles, dmsTarget,
                    dmsContentObjectInfos);

            attachmentsContentObjects.addAll(generateAttachmentsContentObjects(ticket, articles));

            if (!attachmentsContentObjects.isEmpty()) {
                try {
                    dmsOutPort.addContentObjectsToIncoming(dmsTarget, attachmentsContentObjects);
                } catch (DmsException e) {
                    //communication error to eAkte
                    sendMail(dmsHandlerProperties.getSendErrorsToMail(), dmsHandlerProperties.getEAkteCommunicationErrorSubject(),
                            dmsHandlerProperties.getEAkteCommuniationSubjectBody().formatted(ticket.getNumber(), ticket.getEakteCooTarget(), e.getDmsError()));
                    throw e;
                }
            }

            final UpdateTicketDTOV2 updateTicketDTO = new UpdateTicketDTOV2();
            updateTicketDTO.setId(ticket.getId());
            updateTicketDTO.setEakteWiederaufsetzpunkt(articles.getLast().getId());

            ticketingOutPort.updateTicket(updateTicketDTO, null);

            if (dmsHandlerProperties.getActionCooTargetChanged().equals(event.action())) {
                final CreateArticleDTOV2 createArticleDTOV2 = createArticleDTO(ticket);
                ticketingOutPort.createNewArticle(ticket.getId(), createArticleDTOV2,
                        null, null, null, null);
            }

            log.info("Event handled successfully");
        } catch (final Exception e) {
            log.error("Exception during event handling: {}", e.getMessage());
        }
    }

    private boolean isRelevantEvent(final Event event) {
        log.debug("checking event: {}", event);
        if (dmsHandlerProperties.getRelevantActions().contains(event.action()) && event.eakteCooTarget() != null && !event.eakteCooTarget().isEmpty()) {
            //if state-changed then only true if state is now closed
            return !dmsHandlerProperties.getActionStateChanged().equals(event.action()) || STATE_CLOSED.equals(event.status());
        } else {
            return false;
        }
    }

    private boolean ticketMeetsRequirements(final TicketInternal ticket) {
        log.debug("Checking ticket requirements: {}", ticket.getEakteCooTarget());
        if (isPresent(ticket.getEakteUserlogin()) && isPresent(ticket.getEakteCooTarget())) {
            //either joboe AND jobposition need to be present or none of the two
            return (isPresent(ticket.getEakteJoboe()) && isPresent(ticket.getEakteJobposition()))
                    || (!isPresent(ticket.getEakteJoboe()) && !isPresent(ticket.getEakteJobposition()));
        } else {
            return false;
        }
    }

    private boolean isPresent(final String str) {
        return str != null && !str.isEmpty();
    }

    @SuppressWarnings({ "PMD.CyclomaticComplexity", "PMD.CognitiveComplexity" })
    private List<DmsContentObjectRequest> processTicketHistoryAndCommunication(final TicketInternal ticket, final List<ArticleInternal> articles,
            final DmsTarget dmsTarget, final List<DmsContentObjectInfo> dmsContentObjectInfos) {
        final List<DmsContentObjectRequest> addToIncomingContentObject = new ArrayList<>(List.of());
        final TicketHistory ticketHistory = ticketingOutPort.getTicketHistory(ticket.getId());
        final DmsContentObjectRequest historyContentObject = generateHistoryContentObject(ticketHistory);

        final DmsContentObjectRequest communicationContentObject = generateCommunicationContentObject(ticket, articles);

        if (dmsContentObjectInfos.isEmpty()) {
            addToIncomingContentObject.add(historyContentObject);
            addToIncomingContentObject.add(communicationContentObject);
        } else {
            final DmsContentObjectInfo dmsHistoryContentObject = getContentObject(dmsContentObjectInfos, dmsHandlerProperties.getHistoryFilename(),
                    HISTORY_FILEEXTENSION);

            if (dmsHistoryContentObject == null) {
                addToIncomingContentObject.add(historyContentObject);
            } else {
                try {
                    dmsOutPort.updateContentObject(new DmsTarget(dmsHistoryContentObject.getCoo(), dmsTarget), historyContentObject);
                } catch (DmsException e) {
                    if (e.getStatus() == HttpStatus.BAD_REQUEST) {
                        sendMailToLastUpdater(ticket, dmsHandlerProperties.getEAkteCommunicationErrorSubject(),
                                dmsHandlerProperties.getEAkteCommuniationSubjectBody().formatted(ticket.getNumber(), ticket.getEakteCooTarget(),
                                        e.getDmsError()));
                    }
                    throw e;
                }
            }

            final DmsContentObjectInfo dmsCommunicationContentObject = getContentObject(dmsContentObjectInfos, dmsHandlerProperties.getCommunicationFilename(),
                    COMMUNICATION_FILEEXTENSION);

            if (dmsCommunicationContentObject == null) {
                addToIncomingContentObject.add(communicationContentObject);
            } else {
                try {
                    dmsOutPort.updateContentObject(new DmsTarget(dmsCommunicationContentObject.getCoo(), dmsTarget), communicationContentObject);
                } catch (DmsException e) {
                    if (e.getStatus() == HttpStatus.BAD_REQUEST) {
                        sendMailToLastUpdater(ticket, dmsHandlerProperties.getEAkteCommunicationErrorSubject(),
                                dmsHandlerProperties.getEAkteCommuniationSubjectBody().formatted(ticket.getNumber(), ticket.getEakteCooTarget(),
                                        e.getDmsError()));
                    }
                    throw e;
                }
            }

        }

        return addToIncomingContentObject;
    }

    private DmsContentObjectInfo getContentObject(final List<DmsContentObjectInfo> dmsContentObjectInfos, final String filename, final String fileextension) {
        return dmsContentObjectInfos.stream()
                .filter(object -> Objects.equals(object.getFilename(), filename)
                        && Objects.equals(object.getFileextension(), fileextension))
                .findFirst()
                .orElse(null);
    }

    private DmsContentObjectRequest generateHistoryContentObject(final TicketHistory history) {
        final String html = htmlGenerationOutPort.generateHistoryHtml(history);
        final byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        return new DmsContentObjectRequest(dmsHandlerProperties.getHistoryFilename() + "." + HISTORY_FILEEXTENSION, new ByteArrayInputStream(bytes));
    }

    private DmsContentObjectRequest generateCommunicationContentObject(final TicketInternal ticket, final List<ArticleInternal> articles) {
        final User customer = ticketingOutPort.getUserInfo(ticket.getCustomerId());
        final User owner = ticketingOutPort.getUserInfo(ticket.getOwnerId());

        final String html = htmlGenerationOutPort.generateCommunicationHtml(ticket, articles, customer, owner);
        final byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        return new DmsContentObjectRequest(dmsHandlerProperties.getCommunicationFilename() + "." + COMMUNICATION_FILEEXTENSION,
                new ByteArrayInputStream(bytes));
    }

    private List<DmsContentObjectRequest> generateAttachmentsContentObjects(final TicketInternal ticket, final List<ArticleInternal> articles) {
        final List<ArticleInternal> articlesToSave;
        if (ticket.getEakteWiederaufsetzpunkt() != null) {
            final ArticleInternal lastSavedArticle = articles.stream()
                    .filter(article -> Objects.equals(article.getId(), ticket.getEakteWiederaufsetzpunkt()))
                    .findFirst()
                    .orElse(null);

            if (lastSavedArticle != null) {
                final int lastSavedArticleIndex = articles.indexOf(lastSavedArticle);
                articlesToSave = articles.stream()
                        .skip(lastSavedArticleIndex + 1)
                        .toList();
            } else {
                throw new IllegalStateException("The ticket with id %s does not contain any article whose ID matches to the EakteWiederaufsetzpunkt %s"
                        .formatted(ticket.getId(), ticket.getEakteWiederaufsetzpunkt()));
            }
        } else {
            articlesToSave = articles;
        }

        final List<DmsContentObjectRequest> dmsContentObjectRequests = new ArrayList<>(List.of());

        articlesToSave.forEach(article -> {
            final List<ArticleAttachment> attachments = article.getAttachments();
            if (attachments != null) {
                attachments.forEach(attachment -> {
                    final InputStream content = ticketingOutPort.getAttachmentContent(article.getTicketId(), article.getId(), attachment.getId());
                    dmsContentObjectRequests.add(new DmsContentObjectRequest(article.getId() + "_" + attachment.getFilename(), content));
                });
            }
        });
        return dmsContentObjectRequests;
    }

    private void sendMailToLastUpdater(final TicketInternal ticket, final String subject, final String body) {
        final User recipientInfos = ticketingOutPort.getUserInfo(String.valueOf(ticket.getUpdatedById()));
        if (recipientInfos != null) {
            final String mail = recipientInfos.getEmail();
            if (mail != null) {
                if (mail.endsWith(ALLOWED_MAIL_ADDRESS)) {
                    final String recipient = recipientInfos.getEmail();
                    final String environment = dmsHandlerProperties.getEnvironment();
                    sendMailOutPort.sendMail(new MailMessage(recipient, "[" + environment + "] " + subject, body));
                } else {
                    throw new IllegalArgumentException("The user with id %s is external"
                            .formatted(ticket.getUpdatedById()));
                }
            } else {
                throw new IllegalArgumentException("No mail address is set for the user with id %s"
                        .formatted(ticket.getUpdatedById()));
            }
        } else {
            throw new IllegalArgumentException("The user with id %s could not be found"
                    .formatted(ticket.getUpdatedById()));
        }
    }

    private void sendMail(final String recipient, final String subject, final String body) {
        final String environment = dmsHandlerProperties.getEnvironment();
        sendMailOutPort.sendMail(new MailMessage(recipient, "[" + environment + "] " + subject, body));
    }

    private CreateArticleDTOV2 createArticleDTO(final TicketInternal ticket) {
        final CreateArticleDTOV2 createArticleDTO = new CreateArticleDTOV2();
        createArticleDTO.setContentType("text/html");
        createArticleDTO.setSubject(dmsHandlerProperties.getCooChangedArticleSubject());
        createArticleDTO.setInternal(true);
        createArticleDTO.setBody(dmsHandlerProperties.getCooChangedArticleBody().formatted(dmsHandlerProperties.getEakteWebUrlPath()
                + ticket.getEakteCooTarget()));
        return createArticleDTO;
    }
}
