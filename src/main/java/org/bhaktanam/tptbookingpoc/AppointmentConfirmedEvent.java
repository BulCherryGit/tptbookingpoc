package org.bhaktanam.tptbookingpoc;

import java.time.Instant;

public record AppointmentConfirmedEvent(String clinicId, String appointmentId, String recipientEmail,
                                        String clinicName, String clinicPhone, Instant startsAt, String timezone) {
}
