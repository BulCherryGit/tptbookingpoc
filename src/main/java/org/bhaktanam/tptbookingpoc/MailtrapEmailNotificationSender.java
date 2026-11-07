package org.bhaktanam.tptbookingpoc;

import io.mailtrap.client.MailtrapClient;
import io.mailtrap.config.MailtrapConfig;
import io.mailtrap.factory.MailtrapClientFactory;
import io.mailtrap.model.request.emails.Address;
import io.mailtrap.model.request.emails.MailtrapMail;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class MailtrapEmailNotificationSender implements EmailNotificationSender {
    private final MailtrapClient client;
    private final String senderEmail;

    public MailtrapEmailNotificationSender(
            @Value("${mailtrap.api-token:}") String apiToken,
            @Value("${mailtrap.from-email:}") String senderEmail) {
        this.senderEmail = senderEmail.trim();
        if (apiToken.isBlank()) {
            this.client = null;
        } else {
            if (this.senderEmail.isBlank()) {
                throw new IllegalStateException("MAILTRAP_FROM_EMAIL must be set when MAILTRAP_API_TOKEN is configured");
            }
            MailtrapConfig config = new MailtrapConfig.Builder().token(apiToken).build();
            this.client = MailtrapClientFactory.createMailtrapClient(config);
        }
    }

    @Override
    public boolean isConfigured() {
        return client != null;
    }

    @Override
    public void send(String recipient, String subject, String body) {
        if (client == null) {
            throw new IllegalStateException("Mailtrap email sending is not configured");
        }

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
