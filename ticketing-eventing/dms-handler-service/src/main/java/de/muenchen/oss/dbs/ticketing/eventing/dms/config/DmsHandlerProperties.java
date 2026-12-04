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
public class DmsHandlerProperties {
    @NotNull
    private List<String> relevantActions;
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
    private String cooChangeErrorMailSubject;
    @NotNull
    private String cooChangeErrorMailBody;
    @NotNull
    private String eakteWebBaseUrl;
    @NotNull
    private String eakteWebIncomeUrlPath;
}
