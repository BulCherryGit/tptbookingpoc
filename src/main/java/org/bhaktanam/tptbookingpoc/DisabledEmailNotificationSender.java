package org.bhaktanam.tptbookingpoc;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.email.provider", havingValue = "disabled", matchIfMissing = true)
public class DisabledEmailNotificationSender implements EmailNotificationSender {
    @Override
    public boolean isConfigured() {
        return false;
    }

    @Override
    public void send(String recipient, String subject, String body) {
        throw new IllegalStateException("Email sending is disabled");
    }
}
