package org.bhaktanam.tptbookingpoc;

import java.time.Instant;

public record AppointmentConfirmedEvent(String clinicId, String appointmentId, String recipientName,
                                        String recipientEmail, String clinicName, String clinicPhone,
                                        String serviceName, String providerName, Instant startsAt, String timezone) {
}
