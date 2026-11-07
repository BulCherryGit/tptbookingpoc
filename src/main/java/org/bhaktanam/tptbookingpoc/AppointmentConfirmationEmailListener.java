package org.bhaktanam.tptbookingpoc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Component
public class AppointmentConfirmationEmailListener {
    private static final Logger LOGGER = LoggerFactory.getLogger(AppointmentConfirmationEmailListener.class);
    private static final DateTimeFormatter APPOINTMENT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy 'at' h:mm a", Locale.ENGLISH);

    private final EmailNotificationSender emailSender;
    private final JdbcTemplate jdbc;

    public AppointmentConfirmationEmailListener(EmailNotificationSender emailSender, JdbcTemplate jdbc) {
        this.emailSender = emailSender;
        this.jdbc = jdbc;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendConfirmation(AppointmentConfirmedEvent event) {
        if (event.recipientEmail() == null || event.recipientEmail().isBlank()) {
            LOGGER.info("No email address is available for confirmed appointment {}", event.appointmentId());
            return;
        }
        if (!emailSender.isConfigured()) {
            LOGGER.info("Mailtrap is not configured; confirmation email for appointment {} remains simulated",
                    event.appointmentId());
            return;
        }

        String body = messageBody(event);
        try {
            emailSender.send(event.recipientEmail(), "Appointment confirmed - " + event.clinicName(), body);
        } catch (RuntimeException exception) {
            updateEmailMessage(event, body, "FAILED");
            LOGGER.error("Could not send confirmation email for appointment {}", event.appointmentId(), exception);
            return;
        }
        updateEmailMessage(event, body, "SENT");
        LOGGER.info("Confirmation email sent for appointment {}", event.appointmentId());
    }

    private void updateEmailMessage(AppointmentConfirmedEvent event, String body, String status) {
        jdbc.update("UPDATE messages SET status = ?, body = ?, created_epoch_ms = ? " +
                        "WHERE clinic_id = ? AND appointment_id = ? AND channel = 'EMAIL' AND recipient = ?",
                status, body, System.currentTimeMillis(), event.clinicId(), event.appointmentId(), event.recipientEmail());
    }

    private String messageBody(AppointmentConfirmedEvent event) {
        String appointmentTime = event.startsAt().atZone(ZoneId.of(event.timezone())).format(APPOINTMENT_TIME_FORMAT);
        return "Your appointment is confirmed.\n\n" +
                "Clinic: " + event.clinicName() + "\n" +
                "Date and time: " + appointmentTime + " (" + event.timezone() + ")\n\n" +
                "For changes, please contact the clinic at " + event.clinicPhone() + ".";
    }
}
