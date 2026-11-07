package org.bhaktanam.tptbookingpoc;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Configuration
public class ClinicDataSeeder {
    @Bean
    ApplicationRunner seedClinics(JdbcTemplate jdbcTemplate) {
        return args -> {
            if (Boolean.TRUE.equals(jdbcTemplate.queryForObject("SELECT COUNT(*) > 0 FROM clinics", Boolean.class))) {
                return;
            }

            List<ClinicSeed> clinics = List.of(
                    new ClinicSeed("sunrise-dental", "Sunrise Dental", "18 Harbour Street, Sydney NSW",
                            "+61 2 9000 1000", "#0E7490", "Friendly family dental care in the heart of Sydney.",
                            "Dentist", "Dr Maya Chen", "Dr Oliver Reed", "Dental check-up", "Teeth cleaning"),
                    new ClinicSeed("city-physio", "City Physio", "42 George Street, Sydney NSW",
                            "+61 2 9000 2000", "#15803D", "Personalised physiotherapy and movement care.",
                            "Physiotherapist", "Alex Morgan", "Jordan Lee", "Initial physiotherapy", "Follow-up physiotherapy"),
                    new ClinicSeed("harbour-medical", "Harbour Medical", "7 Bay Road, Sydney NSW",
                            "+61 2 9000 3000", "#7C3AED", "Primary care for the whole family.",
                            "General Practitioner", "Dr Priya Shah", "Dr Noah Williams", "General consultation", "Health review"));

            for (ClinicSeed clinic : clinics) {
                seedClinic(jdbcTemplate, clinic);
            }
        };
    }

    private void seedClinic(JdbcTemplate jdbc, ClinicSeed clinic) {
        String clinicId = clinic.slug();
        jdbc.update("INSERT INTO clinics (id, slug, name, address, phone, timezone, accent_color, description) " +
                        "VALUES (?, ?, ?, ?, ?, 'Australia/Sydney', ?, ?)",
                clinicId, clinic.slug(), clinic.name(), clinic.address(), clinic.phone(), clinic.accentColor(), clinic.description());

        String serviceOne = clinic.slug() + "-service-1";
        String serviceTwo = clinic.slug() + "-service-2";
        jdbc.update("INSERT INTO services (id, clinic_id, name, duration_minutes, buffer_minutes, fee) VALUES (?, ?, ?, 30, 10, ?)",
                serviceOne, clinicId, clinic.serviceOne(), new BigDecimal("95.00"));
        jdbc.update("INSERT INTO services (id, clinic_id, name, duration_minutes, buffer_minutes, fee) VALUES (?, ?, ?, 45, 10, ?)",
                serviceTwo, clinicId, clinic.serviceTwo(), new BigDecimal("135.00"));

        String providerOne = clinic.slug() + "-provider-1";
        String providerTwo = clinic.slug() + "-provider-2";
        insertProvider(jdbc, clinicId, providerOne, clinic.providerOne(), clinic.role(), clinic.serviceOne());
        insertProvider(jdbc, clinicId, providerTwo, clinic.providerTwo(), clinic.role(), clinic.serviceTwo());
        jdbc.update("INSERT INTO provider_services (clinic_id, provider_id, service_id) VALUES (?, ?, ?)", clinicId, providerOne, serviceOne);
        jdbc.update("INSERT INTO provider_services (clinic_id, provider_id, service_id) VALUES (?, ?, ?)", clinicId, providerOne, serviceTwo);
        jdbc.update("INSERT INTO provider_services (clinic_id, provider_id, service_id) VALUES (?, ?, ?)", clinicId, providerTwo, serviceOne);
        jdbc.update("INSERT INTO provider_services (clinic_id, provider_id, service_id) VALUES (?, ?, ?)", clinicId, providerTwo, serviceTwo);

        jdbc.update("INSERT INTO providers (id, clinic_id, display_name, role_name, specialty, bookable) " +
                        "VALUES (?, ?, 'Taylor Quinn', 'Receptionist', 'Front desk', FALSE)",
                id(), clinicId);

        LocalDate firstShiftDate = LocalDate.now(ZoneId.of("Australia/Sydney"));
        for (int day = 0; day < 45; day++) {
            LocalDate shiftDate = firstShiftDate.plusDays(day);
            if (shiftDate.getDayOfWeek().getValue() > 5) {
                continue;
            }
            insertShift(jdbc, clinicId, providerOne, shiftDate);
            insertShift(jdbc, clinicId, providerTwo, shiftDate);
        }
    }

    private void insertProvider(JdbcTemplate jdbc, String clinicId, String providerId,
                                String name, String role, String serviceName) {
        jdbc.update("INSERT INTO providers (id, clinic_id, display_name, role_name, specialty, bookable) VALUES (?, ?, ?, ?, ?, TRUE)",
                providerId, clinicId, name, role, serviceName);
    }

    private void insertShift(JdbcTemplate jdbc, String clinicId, String providerId, LocalDate shiftDate) {
        jdbc.update("INSERT INTO shifts (id, clinic_id, provider_id, shift_date, starts_at, ends_at, break_starts_at, break_ends_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", id(), clinicId, providerId, shiftDate,
                LocalTime.of(9, 0), LocalTime.of(17, 0), LocalTime.of(12, 30), LocalTime.of(13, 0));
    }

    private String id() {
        return UUID.randomUUID().toString();
    }

    private record ClinicSeed(String slug, String name, String address, String phone, String accentColor,
                              String description, String role, String providerOne, String providerTwo,
                              String serviceOne, String serviceTwo) {
    }
}
