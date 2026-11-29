package org.bhaktanam.tptbookingpoc;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class BookingService {
    private static final long MINIMUM_LEAD_MILLIS = 2 * 60 * 60 * 1000L;
    private static final long MAXIMUM_ADVANCE_MILLIS = 60L * 24 * 60 * 60 * 1000;
    private static final int MAX_AVAILABILITY_DAYS = 30;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ApplicationEventPublisher eventPublisher;
    private final SecureRandom secureRandom = new SecureRandom();

    public BookingService(JdbcTemplate jdbc, TransactionTemplate transactions,
                          ApplicationEventPublisher eventPublisher) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.eventPublisher = eventPublisher;
    }

    public ClinicView clinic() {
        TenantContext.Tenant tenant = TenantContext.get();
        return new ClinicView(tenant.slug(), tenant.name(), tenant.address(), tenant.phone(), tenant.timezone(),
                tenant.accentColor(), tenant.description());
    }

    public List<PortalClinicView> clinics() {
        return jdbc.query("SELECT slug, name, accent_color FROM clinics WHERE active = TRUE ORDER BY name",
                (rs, rowNum) -> new PortalClinicView(rs.getString("slug"), rs.getString("name"),
                        rs.getString("accent_color")));
    }

    public List<ServiceView> services() {
        String clinicId = TenantContext.get().id();
        return jdbc.query("SELECT id, name, duration_minutes, buffer_minutes, fee FROM services " +
                        "WHERE clinic_id = ? AND active = TRUE ORDER BY name",
                (rs, rowNum) -> new ServiceView(rs.getString("id"), rs.getString("name"),
                        rs.getInt("duration_minutes"), rs.getInt("buffer_minutes"), rs.getBigDecimal("fee")),
                clinicId);
    }

    public List<SlotView> availability(String serviceId, LocalDate from, LocalDate to, String providerId) {
        return availability(serviceId, from, to, providerId, null, null, null);
    }

    public List<SlotView> availability(String serviceId, LocalDate from, LocalDate to, String providerId,
                                       DayOfWeek dayOfWeek, LocalTime afterTime, LocalTime beforeTime) {
        validateDateRange(from, to);
        validateTimeRange(afterTime, beforeTime);
        TenantContext.Tenant tenant = TenantContext.get();
        ServiceView service = service(serviceId);
        ZoneId zone = ZoneId.of(tenant.timezone());
        return findOpenSlots(tenant, service, from, to, providerId).stream()
                .filter(slot -> {
                    LocalDateTime clinicStart = LocalDateTime.ofInstant(slot.startsAt(), zone);
                    return (dayOfWeek == null || clinicStart.getDayOfWeek() == dayOfWeek)
                            && (afterTime == null || clinicStart.toLocalTime().isAfter(afterTime))
                            && (beforeTime == null || clinicStart.toLocalTime().isBefore(beforeTime));
                })
                .toList();
    }

    public BookingView book(BookingRequest request) {
        validateBookingRequest(request);
        TenantContext.Tenant tenant = TenantContext.get();
        ServiceView service = service(request.serviceId());
        Instant start = request.startsAt();
        if (start == null) {
            throw badRequest("startsAt must be a valid ISO-8601 timestamp");
        }
        if (start.toEpochMilli() < System.currentTimeMillis() + MINIMUM_LEAD_MILLIS ||
                start.toEpochMilli() > System.currentTimeMillis() + MAXIMUM_ADVANCE_MILLIS) {
            throw badRequest("The selected appointment is outside the bookable time window");
        }

        return transactions.execute(status -> {
            List<Provider> candidates = eligibleProviders(tenant.id(), service.id(), request.providerId());
            for (Provider provider : candidates) {
                List<String> locked = jdbc.query("SELECT id FROM providers WHERE id = ? AND clinic_id = ? " +
                                "AND active = TRUE AND bookable = TRUE FOR UPDATE",
                        (rs, rowNum) -> rs.getString(1), provider.id(), tenant.id());
                if (locked.isEmpty()) {
                    continue;
                }

                LocalDate date = start.atZone(ZoneId.of(tenant.timezone())).toLocalDate();
                boolean slotStillOpen = findOpenSlots(tenant, service, date, date, provider.id()).stream()
                        .anyMatch(slot -> slot.startsAt().equals(start));
                if (!slotStillOpen) {
                    continue;
                }

                String patientId = UUID.randomUUID().toString();
                jdbc.update("INSERT INTO patients (id, clinic_id, full_name, phone, email, sms_consent) " +
                                "VALUES (?, ?, ?, ?, ?, ?)",
                        patientId, tenant.id(), request.patient().name().trim(), request.patient().phone().trim(),
                        blankToNull(request.patient().email()), request.patient().smsConsent());

                String token = newManageToken();
                String appointmentId = UUID.randomUUID().toString();
                long startsAt = start.toEpochMilli();
                long endsAt = startsAt + service.durationMinutes() * 60_000L;
                long now = System.currentTimeMillis();
                jdbc.update("INSERT INTO appointments (id, clinic_id, provider_id, service_id, patient_id, " +
                                "starts_epoch_ms, ends_epoch_ms, status, manage_token, token_expires_epoch_ms, created_epoch_ms) " +
                                "VALUES (?, ?, ?, ?, ?, ?, ?, 'BOOKED', ?, ?, ?)",
                        appointmentId, tenant.id(), provider.id(), service.id(), patientId, startsAt, endsAt,
                        token, startsAt, now);

                String manageUrl = "/api/public/manage/" + token;
                String messageBody = "Hello " + request.patient().name().trim() + ",\n\n" +
                        "We’re pleased to confirm that your " + service.name() + " appointment has been booked.\n\n" +
                        "Appointment details:\n" +
                        "Clinic: " + tenant.name() + "\n" +
                        "Service: " + service.name() + "\n" +
                        "Provider: " + provider.name() + "\n" +
                        "Date and time: " + start.atZone(ZoneId.of(tenant.timezone())) + "\n\n" +
                        "Please confirm or manage your appointment here: " + manageUrl;
                addMessage(tenant.id(), appointmentId, "EMAIL", request.patient().email(), messageBody, now);
                if (request.patient().smsConsent()) {
                    addMessage(tenant.id(), appointmentId, "SMS", request.patient().phone(),
                            messageBody + " Reply STOP to opt out.", now);
                }

                return new BookingView(appointmentId, "BOOKED", start, start.plusSeconds(service.durationMinutes() * 60L),
                        service.name(), provider.name(), manageUrl);
            }
            throw new BookingException(BookingException.Reason.CONFLICT,
                    "That slot was just taken or is no longer available. Please choose another time.");
        });
    }

    public ManageView confirm(String token) {
        return updateAppointment(token, "CONFIRMED", null);
    }

    public ManageView cancel(String token, String reason) {
        String normalizedReason = reason == null ? "Patient request" : reason.trim();
        if (normalizedReason.length() > 200) {
            throw badRequest("Cancellation reason must be 200 characters or fewer");
        }
        return updateAppointment(token, "CANCELLED", normalizedReason);
    }

    public ManageView appointmentForManageLink(String token) {
        TenantContext.Tenant tenant = TenantContext.get();
        long now = System.currentTimeMillis();
        List<ManageView> appointments = jdbc.query("SELECT a.id, a.status, a.starts_epoch_ms, a.token_expires_epoch_ms, " +
                        "s.name AS service_name, " +
                        "p.display_name AS provider_name FROM appointments a " +
                        "JOIN services s ON s.id = a.service_id AND s.clinic_id = a.clinic_id " +
                        "JOIN providers p ON p.id = a.provider_id AND p.clinic_id = a.clinic_id " +
                        "WHERE a.clinic_id = ? AND a.manage_token = ? AND a.token_expires_epoch_ms > ?",
                (rs, rowNum) -> new ManageView(rs.getString("id"), rs.getString("status"),
                        Instant.ofEpochMilli(rs.getLong("starts_epoch_ms")), rs.getLong("token_expires_epoch_ms"),
                        rs.getString("service_name"), rs.getString("provider_name")), tenant.id(), token, now);
        if (appointments.isEmpty()) {
            throw new BookingException(BookingException.Reason.NOT_FOUND,
                    "This appointment link is invalid or has expired");
        }
        return appointments.getFirst();
    }

    private ManageView updateAppointment(String token, String newStatus, String reason) {
        TenantContext.Tenant tenant = TenantContext.get();
        long now = System.currentTimeMillis();
        return transactions.execute(status -> {
            List<AppointmentRecord> appointments = jdbc.query("SELECT a.id, a.status, a.starts_epoch_ms, a.token_expires_epoch_ms, " +
                            "s.name AS service_name, p.display_name AS provider_name, " +
                            "patients.full_name AS patient_name, patients.email AS patient_email " +
                            "FROM appointments a " +
                            "JOIN services s ON s.id = a.service_id AND s.clinic_id = a.clinic_id " +
                            "JOIN providers p ON p.id = a.provider_id AND p.clinic_id = a.clinic_id " +
                            "JOIN patients ON patients.id = a.patient_id AND patients.clinic_id = a.clinic_id " +
                            "WHERE a.clinic_id = ? AND a.manage_token = ? FOR UPDATE",
                    (rs, rowNum) -> new AppointmentRecord(rs.getString("id"), rs.getString("status"),
                            Instant.ofEpochMilli(rs.getLong("starts_epoch_ms")), rs.getLong("token_expires_epoch_ms"),
                            rs.getString("service_name"), rs.getString("provider_name"),
                            rs.getString("patient_name"), rs.getString("patient_email")),
                    tenant.id(), token);
            if (appointments.isEmpty() || appointments.getFirst().tokenExpiresAt() <= now) {
                throw new BookingException(BookingException.Reason.NOT_FOUND,
                        "This appointment link is invalid or has expired");
            }

            AppointmentRecord appointment = appointments.getFirst();
            if ("CANCELLED".equals(appointment.status())) {
                throw new BookingException(BookingException.Reason.CONFLICT,
                        "This appointment has already been cancelled");
            }
            if ("CONFIRMED".equals(newStatus) && "BOOKED".equals(appointment.status())) {
                jdbc.update("UPDATE appointments SET status = 'CONFIRMED' WHERE id = ? AND clinic_id = ?",
                        appointment.id(), tenant.id());
                eventPublisher.publishEvent(new AppointmentConfirmedEvent(tenant.id(), appointment.id(),
                        appointment.patientName(), appointment.patientEmail(), tenant.name(), tenant.phone(),
                        appointment.serviceName(), appointment.providerName(), appointment.startsAt(), tenant.timezone()));
            } else if ("CANCELLED".equals(newStatus) &&
                    ("BOOKED".equals(appointment.status()) || "CONFIRMED".equals(appointment.status()))) {
                jdbc.update("UPDATE appointments SET status = 'CANCELLED', cancel_reason = ? WHERE id = ? AND clinic_id = ?",
                        reason, appointment.id(), tenant.id());
            } else if (!newStatus.equals(appointment.status())) {
                throw new BookingException(BookingException.Reason.CONFLICT,
                        "This appointment can no longer be changed");
            }

            return new ManageView(appointment.id(), newStatus, appointment.startsAt(), appointment.tokenExpiresAt(),
                    appointment.serviceName(), appointment.providerName());
        });
    }

    private List<SlotView> findOpenSlots(TenantContext.Tenant tenant, ServiceView service,
                                         LocalDate from, LocalDate to, String providerId) {
        String clinicId = tenant.id();
        ZoneId zone = ZoneId.of(tenant.timezone());
        List<Provider> providers = eligibleProviders(clinicId, service.id(), providerId);
        if (providers.isEmpty()) {
            return List.of();
        }

        List<String> providerIds = providers.stream().map(Provider::id).toList();
        String placeholders = providerIds.stream().map(ignored -> "?").collect(Collectors.joining(","));
        List<Object> shiftParameters = new ArrayList<>();
        shiftParameters.add(clinicId);
        shiftParameters.add(from);
        shiftParameters.add(to);
        shiftParameters.addAll(providerIds);
        List<Shift> shifts = jdbc.query("SELECT provider_id, shift_date, starts_at, ends_at, break_starts_at, break_ends_at " +
                        "FROM shifts WHERE clinic_id = ? AND shift_date BETWEEN ? AND ? AND provider_id IN (" + placeholders + ") " +
                        "ORDER BY shift_date, starts_at",
                (rs, rowNum) -> new Shift(rs.getString("provider_id"), rs.getDate("shift_date").toLocalDate(),
                        rs.getTime("starts_at").toLocalTime(), rs.getTime("ends_at").toLocalTime(),
                        timeOrNull(rs.getTime("break_starts_at")), timeOrNull(rs.getTime("break_ends_at"))),
                shiftParameters.toArray());

        Instant queryFrom = from.atStartOfDay(zone).toInstant().minusSeconds(86_400);
        Instant queryTo = to.plusDays(1).atStartOfDay(zone).toInstant().plusSeconds(86_400);
        List<Object> appointmentParameters = new ArrayList<>();
        appointmentParameters.add(clinicId);
        appointmentParameters.add(queryTo.toEpochMilli());
        appointmentParameters.add(queryFrom.toEpochMilli());
        appointmentParameters.addAll(providerIds);
        List<AppointmentBlock> blocks = jdbc.query("SELECT a.provider_id, a.starts_epoch_ms, a.ends_epoch_ms, " +
                        "s.buffer_minutes FROM appointments a JOIN services s ON s.id = a.service_id AND s.clinic_id = a.clinic_id " +
                        "WHERE a.clinic_id = ? AND a.status IN ('BOOKED', 'CONFIRMED') AND a.starts_epoch_ms < ? " +
                        "AND a.ends_epoch_ms + (s.buffer_minutes * 60000) > ? AND a.provider_id IN (" + placeholders + ")",
                (rs, rowNum) -> new AppointmentBlock(rs.getString("provider_id"), rs.getLong("starts_epoch_ms"),
                        rs.getLong("ends_epoch_ms") + rs.getInt("buffer_minutes") * 60_000L),
                appointmentParameters.toArray());
        Map<String, List<AppointmentBlock>> blocksByProvider = blocks.stream()
                .collect(Collectors.groupingBy(AppointmentBlock::providerId));
        Map<String, Provider> providersById = providers.stream().collect(Collectors.toMap(Provider::id, p -> p));

        Instant minimumStart = Instant.now().plusMillis(MINIMUM_LEAD_MILLIS);
        Instant maximumStart = Instant.now().plusMillis(MAXIMUM_ADVANCE_MILLIS);
        List<SlotView> result = new ArrayList<>();
        for (Shift shift : shifts) {
            LocalDateTime shiftStart = LocalDateTime.of(shift.date(), shift.startsAt());
            LocalDateTime shiftEnd = LocalDateTime.of(shift.date(), shift.endsAt());
            for (LocalDateTime candidate = shiftStart;
                 !candidate.plusMinutes(service.durationMinutes() + service.bufferMinutes()).isAfter(shiftEnd);
                 candidate = candidate.plusMinutes(15)) {
                LocalDateTime blockedEnd = candidate.plusMinutes(service.durationMinutes() + service.bufferMinutes());
                if (shift.breakStartsAt() != null && shift.breakEndsAt() != null &&
                        overlaps(candidate.toLocalTime(), blockedEnd.toLocalTime(), shift.breakStartsAt(), shift.breakEndsAt())) {
                    continue;
                }
                Instant startsAt = candidate.atZone(zone).toInstant();
                long blockStart = startsAt.toEpochMilli();
                long blockEnd = blockStart + (service.durationMinutes() + service.bufferMinutes()) * 60_000L;
                if (startsAt.isBefore(minimumStart) || startsAt.isAfter(maximumStart) ||
                        blocksByProvider.getOrDefault(shift.providerId(), List.of()).stream()
                                .anyMatch(block -> blockStart < block.endEpochMs() && block.startEpochMs() < blockEnd)) {
                    continue;
                }
                Provider provider = providersById.get(shift.providerId());
                result.add(new SlotView(startsAt, provider.id(), provider.name()));
            }
        }
        return result.stream().distinct().sorted((left, right) -> left.startsAt().compareTo(right.startsAt()) != 0
                ? left.startsAt().compareTo(right.startsAt()) : left.providerName().compareTo(right.providerName())).toList();
    }

    private List<Provider> eligibleProviders(String clinicId, String serviceId, String providerId) {
        String sql = "SELECT p.id, p.display_name FROM providers p JOIN provider_services ps " +
                "ON ps.provider_id = p.id AND ps.clinic_id = p.clinic_id " +
                "WHERE p.clinic_id = ? AND ps.service_id = ? AND p.bookable = TRUE AND p.active = TRUE" +
                (providerId == null || providerId.isBlank() ? "" : " AND p.id = ?") + " ORDER BY p.id";
        if (providerId == null || providerId.isBlank()) {
            return jdbc.query(sql, (rs, rowNum) -> new Provider(rs.getString("id"), rs.getString("display_name")),
                    clinicId, serviceId);
        }
        return jdbc.query(sql, (rs, rowNum) -> new Provider(rs.getString("id"), rs.getString("display_name")),
                clinicId, serviceId, providerId);
    }

    private ServiceView service(String serviceId) {
        List<ServiceView> services = jdbc.query("SELECT id, name, duration_minutes, buffer_minutes, fee FROM services " +
                        "WHERE clinic_id = ? AND id = ? AND active = TRUE",
                (rs, rowNum) -> new ServiceView(rs.getString("id"), rs.getString("name"),
                        rs.getInt("duration_minutes"), rs.getInt("buffer_minutes"), rs.getBigDecimal("fee")),
                TenantContext.get().id(), serviceId);
        if (services.isEmpty()) {
            throw new BookingException(BookingException.Reason.NOT_FOUND, "Service not found");
        }
        return services.getFirst();
    }

    private void addMessage(String clinicId, String appointmentId, String channel, String recipient,
                            String body, long now) {
        if (recipient == null || recipient.isBlank()) {
            return;
        }
        jdbc.update("INSERT INTO messages (id, clinic_id, appointment_id, channel, recipient, body, status, created_epoch_ms) " +
                        "VALUES (?, ?, ?, ?, ?, ?, 'SIMULATED', ?)",
                UUID.randomUUID().toString(), clinicId, appointmentId, channel, recipient, body, now);
    }

    private String newManageToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void validateDateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw badRequest("from and to must be valid dates, and to must not precede from");
        }

        if (to.toEpochDay() - from.toEpochDay() >= MAX_AVAILABILITY_DAYS) {
            throw badRequest("Availability searches are limited to 30 days");
        }
    }

    private void validateTimeRange(LocalTime afterTime, LocalTime beforeTime) {
        if (afterTime != null && beforeTime != null && !beforeTime.isAfter(afterTime)) {
            throw badRequest("beforeTime must be later than afterTime");
        }
    }

    private void validateBookingRequest(BookingRequest request) {
        if (request == null || request.serviceId() == null || request.serviceId().isBlank() || request.patient() == null) {
            throw badRequest("serviceId and patient details are required");
        }
        PatientRequest patient = request.patient();
        if (patient.name() == null || patient.name().isBlank() || patient.name().length() > 160 ||
                patient.phone() == null || patient.phone().isBlank() || patient.phone().length() > 40) {
            throw badRequest("Patient name and phone are required and must be within the supported length");
        }
        if (patient.email() != null && !patient.email().isBlank() &&
                (patient.email().length() > 254 || !patient.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))) {
            throw badRequest("Patient email address is invalid");
        }
        if ((patient.email() == null || patient.email().isBlank()) && !patient.smsConsent()) {
            throw badRequest("An email address or SMS consent is required to send the booking confirmation");
        }
    }

    private boolean overlaps(LocalTime startsAt, LocalTime endsAt, LocalTime breakStart, LocalTime breakEnd) {
        return startsAt.isBefore(breakEnd) && endsAt.isAfter(breakStart);
    }

    private LocalTime timeOrNull(java.sql.Time time) {
        return time == null ? null : time.toLocalTime();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private BookingException badRequest(String message) {
        return new BookingException(BookingException.Reason.BAD_REQUEST, message);
    }

    public record ClinicView(String slug, String name, String address, String phone, String timezone,
                             String accentColor, String description) {
    }

    public record PortalClinicView(String slug, String name, String accentColor) {
    }

    public record ServiceView(String id, String name, int durationMinutes, int bufferMinutes, BigDecimal fee) {
    }

    public record SlotView(Instant startsAt, String providerId, String providerName) {
    }

    public record PatientRequest(String name, String phone, String email, boolean smsConsent) {
    }

    public record BookingRequest(String serviceId, String providerId, Instant startsAt, PatientRequest patient) {
    }

    public record BookingView(String appointmentId, String status, Instant startsAt, Instant endsAt,
                              String serviceName, String providerName, String manageUrl) {
    }

    public record ManageView(String id, String status, Instant startsAt, long tokenExpiresAt,
                             String serviceName, String providerName) {
    }

    private record AppointmentRecord(String id, String status, Instant startsAt, long tokenExpiresAt,
                                     String serviceName, String providerName, String patientName,
                                     String patientEmail) {
    }

    private record Provider(String id, String name) {
    }

    private record Shift(String providerId, LocalDate date, LocalTime startsAt, LocalTime endsAt,
                         LocalTime breakStartsAt, LocalTime breakEndsAt) {
    }

    private record AppointmentBlock(String providerId, long startEpochMs, long endEpochMs) {
    }
}
