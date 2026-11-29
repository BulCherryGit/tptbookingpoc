package org.bhaktanam.tptbookingpoc;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GmailEmailNotificationSenderTests {
    @Test
    void sendsEncodedMessageToTheBookingRecipient() {
        AtomicReference<String> sentMessage = new AtomicReference<>();
        GmailEmailNotificationSender sender =
                new GmailEmailNotificationSender("clinic@example.com", sentMessage::set);

        sender.send("patient@example.com", "Appointment confirmed - Sunrise Dental", "Your visit is confirmed.");

        String mimeMessage = new String(
                Base64.getUrlDecoder().decode(sentMessage.get()), StandardCharsets.US_ASCII);
        assertTrue(mimeMessage.contains("To: patient@example.com\r\n"));
        assertTrue(mimeMessage.contains("From: Clinic Booking <clinic@example.com>\r\n"));

        String encodedSubject = mimeMessage.lines()
                .filter(line -> line.startsWith("Subject: "))
                .findFirst()
                .orElseThrow()
                .replace("Subject: =?UTF-8?B?", "")
                .replace("?=", "");
        assertEquals("Appointment confirmed - Sunrise Dental",
                new String(Base64.getDecoder().decode(encodedSubject), StandardCharsets.UTF_8));

        String encodedBody = mimeMessage.substring(mimeMessage.indexOf("\r\n\r\n") + 4);
        assertEquals("Your visit is confirmed.",
                new String(Base64.getMimeDecoder().decode(encodedBody), StandardCharsets.UTF_8));
        assertTrue(sender.isConfigured());
    }

    @Test
    void rejectsInvalidRecipientAndSurfacesGmailApiFailures() {
        GmailEmailNotificationSender sender =
                new GmailEmailNotificationSender("clinic@example.com", rawMessage -> {
                    throw new java.io.IOException("Gmail unavailable");
                });

        assertThrows(IllegalArgumentException.class,
                () -> sender.send("patient@example.com\r\nBcc: other@example.com", "Subject", "Body"));
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> sender.send("patient@example.com", "Subject", "Body"));
        assertEquals("Gmail API could not send the appointment email", failure.getMessage());
    }
}
