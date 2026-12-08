package de.muenchen.oss.dbs.ticketing.eventing.dms.config;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

@Configuration
@ConfigurationProperties("dbs.eventing.dms")
@Validated
@Getter
@Setter
@SuppressWarnings("PMD.TooManyFields")
public class DmsHandlerProperties {
    @NotNull
    private List<String> relevantActions;
    @NotNull
    private String dmsApplication;
    @NotNull
    private String actionCooTargetChanged;
    @NotNull
    private String actionStateChanged;
    @NotNull
    private String historyFilename;
    @NotNull
    private String communicationFilename;
    @NotNull
    private String cooChangedArticleSubject;
    @NotNull
    private String cooChangedArticleBody;
    @NotNull
    private String cooAlreadyInUseMailSubject;
    @NotNull
    private String cooAlreadyInUseMailBody;
    @NotNull
    private String cooNotOfIncomingMailSubject;
    @NotNull
    private String cooNotOfIncomingMailBody;
    @NotNull
    private String eAkteCommunicationErrorSubject;
    @NotNull
    private String eAkteCommuniationSubjectBody;
    @NotNull
    private String sendErrorsToMail;
    @NotNull
    private String environment;
    @NotNull
    private String eakteWebUrlPath;
}
