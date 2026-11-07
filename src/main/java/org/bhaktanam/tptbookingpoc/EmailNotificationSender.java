package org.bhaktanam.tptbookingpoc;

public interface EmailNotificationSender {
    boolean isConfigured();

    void send(String recipient, String subject, String body);
}
