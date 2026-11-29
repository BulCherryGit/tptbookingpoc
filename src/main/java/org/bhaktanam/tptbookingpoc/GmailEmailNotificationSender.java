package org.bhaktanam.tptbookingpoc;

import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.Message;
import com.google.auth.http.HttpCredentialsAdapter;
import com.google.auth.oauth2.UserCredentials;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;

@Component
@ConditionalOnProperty(name = "app.email.provider", havingValue = "gmail")
public class GmailEmailNotificationSender implements EmailNotificationSender {
    private static final String APPLICATION_NAME = "TptBookingPoc";
    private static final String SENDER_NAME = "Clinic Booking";
    private static final String USER_ID = "me";

    private final String senderEmail;
    private final GmailMessageDelivery messageDelivery;

    @Autowired
    public GmailEmailNotificationSender(
            @Value("${gmail.client-id:}") String clientId,
            @Value("${gmail.client-secret:}") String clientSecret,
            @Value("${gmail.refresh-token:}") String refreshToken,
            @Value("${gmail.from-email:}") String senderEmail) {
        this(requireEmail(senderEmail, "GMAIL_FROM_EMAIL"),
                createMessageDelivery(clientId, clientSecret, refreshToken));
    }

    GmailEmailNotificationSender(String senderEmail, GmailMessageDelivery messageDelivery) {
        this.senderEmail = requireEmail(senderEmail, "GMAIL_FROM_EMAIL");
        this.messageDelivery = messageDelivery;
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public void send(String recipient, String subject, String body) {
        String toAddress = requireEmail(recipient, "recipient");
        String rawMessage = encodeMessage(toAddress, subject, body);
        try {
            messageDelivery.send(rawMessage);
        } catch (IOException exception) {
            throw new IllegalStateException("Gmail API could not send the appointment email", exception);
        }
    }

    private String encodeMessage(String recipient, String subject, String body) {
        String encodedSubject = Base64.getEncoder()
                .encodeToString(subject.getBytes(StandardCharsets.UTF_8));
        String encodedBody = Base64.getMimeEncoder(76, "\r\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(body.getBytes(StandardCharsets.UTF_8));
        String message = "To: " + recipient + "\r\n"
                + "From: " + SENDER_NAME + " <" + senderEmail + ">\r\n"
                + "Subject: =?UTF-8?B?" + encodedSubject + "?=\r\n"
                + "Date: " + DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(ZoneOffset.UTC)) + "\r\n"
                + "MIME-Version: 1.0\r\n"
                + "Content-Type: text/plain; charset=UTF-8\r\n"
                + "Content-Transfer-Encoding: base64\r\n"
                + "\r\n"
                + encodedBody;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(message.getBytes(StandardCharsets.US_ASCII));
    }

    private static String requireEmail(String email, String propertyName) {
        if (email == null || !email.matches("^[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+$")) {
            throw new IllegalArgumentException(propertyName + " must be a valid email address");
        }
        return email;
    }

    private static GmailMessageDelivery createMessageDelivery(String clientId, String clientSecret,
                                                              String refreshToken) {
        if (isBlank(clientId) || isBlank(clientSecret) || isBlank(refreshToken)) {
            throw new IllegalStateException(
                    "GMAIL_CLIENT_ID, GMAIL_CLIENT_SECRET, and GMAIL_REFRESH_TOKEN must be set when EMAIL_PROVIDER=gmail");
        }
        UserCredentials credentials = UserCredentials.newBuilder()
                .setClientId(clientId)
                .setClientSecret(clientSecret)
                .setRefreshToken(refreshToken)
                .build();
        Gmail gmail = new Gmail.Builder(
                new NetHttpTransport(),
                GsonFactory.getDefaultInstance(),
                new HttpCredentialsAdapter(credentials))
                .setApplicationName(APPLICATION_NAME)
                .build();
        return rawMessage -> gmail.users().messages()
                .send(USER_ID, new Message().setRaw(rawMessage))
                .execute();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @FunctionalInterface
    interface GmailMessageDelivery {
        void send(String rawMessage) throws IOException;
    }
}
