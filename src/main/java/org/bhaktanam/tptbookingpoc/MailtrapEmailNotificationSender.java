package org.bhaktanam.tptbookingpoc;

import io.mailtrap.client.MailtrapClient;
import io.mailtrap.config.MailtrapConfig;
import io.mailtrap.factory.MailtrapClientFactory;
import io.mailtrap.model.request.emails.Address;
import io.mailtrap.model.request.emails.MailtrapMail;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "app.email.provider", havingValue = "mailtrap")
public class MailtrapEmailNotificationSender implements EmailNotificationSender {
    private final MailtrapClient client;
    private final String senderEmail;

    public MailtrapEmailNotificationSender(
            @Value("${mailtrap.api-token:}") String apiToken,
            @Value("${mailtrap.from-email:}") String senderEmail) {
        this.senderEmail = senderEmail.trim();
        if (apiToken.isBlank()) {
            throw new IllegalStateException("MAILTRAP_API_TOKEN must be set when EMAIL_PROVIDER=mailtrap");
        }
        if (this.senderEmail.isBlank()) {
            throw new IllegalStateException("MAILTRAP_FROM_EMAIL must be set when EMAIL_PROVIDER=mailtrap");
        }
        MailtrapConfig config = new MailtrapConfig.Builder().token(apiToken).build();
        this.client = MailtrapClientFactory.createMailtrapClient(config);
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public void send(String recipient, String subject, String body) {
        MailtrapMail mail = MailtrapMail.builder()
                .from(new Address(senderEmail, "Clinic Booking"))
                .to(List.of(new Address(recipient)))
                .subject(subject)
                .text(body)
                .category("Appointment confirmation")
                .build();
        client.sendingApi().emails().send(mail);
    }
}
