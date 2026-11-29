package org.bhaktanam.tptbookingpoc;

import com.jayway.jsonpath.JsonPath;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.Instant;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

@SpringBootTest(properties = "mailtrap.api-token=")
@AutoConfigureMockMvc
class TptbookingpocApplicationTests {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private BookingService bookingService;

    @MockitoBean
    private EmailNotificationSender emailSender;

    @Test
    void contextLoads() {
    }

    @Test
    void availabilityFiltersWeekdaysAndExclusiveLocalTimeBoundaries() {
        ZoneId clinicZone = ZoneId.of("Australia/Sydney");
        LocalDate from = LocalDate.now(clinicZone).plusDays(2);
        LocalDate to = from.plusDays(13);
        TenantContext.set(new TenantContext.Tenant("sunrise-dental", "sunrise-dental", "Sunrise Dental",
                "Australia/Sydney", "#0E7490", "address", "phone", "description"));
        try {
            List<BookingService.SlotView> sundaySlots = bookingService.availability(
                    "sunrise-dental-service-1", from, to, null, DayOfWeek.SUNDAY, null, null);
            List<BookingService.SlotView> afternoonSlots = bookingService.availability(
                    "sunrise-dental-service-1", from, to, null, null,
                    LocalTime.of(11, 0), LocalTime.of(16, 0));

            assertTrue(sundaySlots.isEmpty());
            assertFalse(afternoonSlots.isEmpty());
            assertTrue(afternoonSlots.stream().allMatch(slot -> {
                var clinicStart = slot.startsAt().atZone(clinicZone);
                return clinicStart.toLocalTime().isAfter(LocalTime.of(11, 0))
                        && clinicStart.toLocalTime().isBefore(LocalTime.of(16, 0));
            }));
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void assistantEndpointIsTenantScopedAndExplainsWhenAiIsDisabled() throws Exception {
        mockMvc.perform(post("/c/sunrise-dental/api/public/assistant/chat")
                        .header("Host", "localhost")
                        .contentType("application/json")
                        .content("{\"conversationId\":\"00000000-0000-0000-0000-000000000001\",\"message\":\"Hello\"}"))
                .andExpect(status().isServiceUnavailable());

        mockMvc.perform(post("/api/public/assistant/chat")
                        .header("Host", "localhost")
                        .contentType("application/json")
                        .content("{\"message\":\"Hello\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/c/sunrise-dental/api/public/assistant/chat")
                        .header("Host", "localhost")
                        .contentType("application/json")
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void clinicPortalsAreResolvedIndependentlyAndUnknownClinicsAreNotFound() throws Exception {
        mockMvc.perform(get("/api/public/clinics").header("Host", "localhost"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        mockMvc.perform(get("/api/public/clinic-info").header("Host", "sunrise-dental.localhost"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("sunrise-dental"))
                .andExpect(jsonPath("$.accentColor").value("#0E7490"));

        mockMvc.perform(get("/api/public/clinic-info").header("Host", "city-physio.localhost"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("city-physio"));

        mockMvc.perform(get("/api/public/clinic-info").header("Host", "missing-clinic.localhost"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/c/sunrise-dental/api/public/clinic-info").header("Host", "localhost"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.slug").value("sunrise-dental"));
    }

    @Test
    void bookingIsAtomicAndCancellationReturnsTheSlotToAvailability() throws Exception {
        LocalDate from = LocalDate.now(ZoneId.of("Australia/Sydney")).plusDays(1);
        LocalDate to = from.plusDays(13);
        String serviceId = "sunrise-dental-service-1";
        String host = "sunrise-dental.localhost";
        String availability = mockMvc.perform(get("/api/public/availability?serviceId=" + serviceId + "&from=" + from + "&to=" + to)
                        .header("Host", host))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> slots = JsonPath.read(availability, "$[*]");
        Map<String, Object> slot = slots.getFirst();
        LocalDate appointmentDate = Instant.parse(slot.get("startsAt").toString())
                .atZone(ZoneId.of("Australia/Sydney")).toLocalDate();
        String availabilityUrl = "/api/public/availability?serviceId=" + serviceId + "&from=" + appointmentDate +
                "&to=" + appointmentDate;
        String bookingJson = bookingJson(serviceId, slot);

        String firstBooking;
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> firstAttempt = executor.submit(() -> mockMvc.perform(post("/api/public/appointments")
                    .header("Host", host).contentType("application/json").content(bookingJson)).andReturn());
            Future<MvcResult> secondAttempt = executor.submit(() -> mockMvc.perform(post("/api/public/appointments")
                    .header("Host", host).contentType("application/json").content(bookingJson)).andReturn());
            MvcResult firstResult = firstAttempt.get();
            MvcResult secondResult = secondAttempt.get();
            List<MvcResult> results = List.of(firstResult, secondResult);
            assertEquals(1, results.stream().filter(result -> result.getResponse().getStatus() == 200).count());
            assertEquals(1, results.stream().filter(result -> result.getResponse().getStatus() == 409).count());
            assertTrue(results.stream().anyMatch(result ->
                    new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8).contains("manageUrl")));
            firstBooking = results.stream().filter(result -> result.getResponse().getStatus() == 200)
                    .findFirst().map(result -> new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8))
                    .orElseThrow();
        }
        String token = tokenFrom(firstBooking);

        mockMvc.perform(get("/api/public/manage/" + token).header("Host", host))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Confirm")));
        when(emailSender.isConfigured()).thenReturn(true);
        mockMvc.perform(post("/api/public/manage/" + token + "/confirm").header("Host", host))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        String appointmentId = JsonPath.read(firstBooking, "$.appointmentId").toString();
        assertEquals("SENT", jdbcTemplate.queryForObject(
                "SELECT status FROM messages WHERE appointment_id = ? AND channel = 'EMAIL'",
                String.class, appointmentId));
        verify(emailSender).send(eq("patient@example.test"), eq("Appointment confirmed - Sunrise Dental"),
                contains("We’re pleased to confirm your appointment."));
        verify(emailSender).send(eq("patient@example.test"), eq("Appointment confirmed - Sunrise Dental"),
                contains("Hello Test Patient"));

        mockMvc.perform(post("/api/public/manage/" + token + "/cancel").header("Host", host)
                        .param("reason", "Patient request"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));

        String updatedAvailability = mockMvc.perform(get(availabilityUrl).header("Host", host))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> returnedSlots = JsonPath.read(updatedAvailability, "$[*]");
        assertEquals(1, returnedSlots.stream().filter(candidate -> slot.get("startsAt").equals(candidate.get("startsAt"))
                && slot.get("providerId").equals(candidate.get("providerId"))).count());
    }

    @Test
    void bookingAndManageTokensCannotCrossClinicBoundaries() throws Exception {
        LocalDate from = LocalDate.now(ZoneId.of("Australia/Sydney")).plusDays(1);
        LocalDate to = from.plusDays(13);
        String availability = mockMvc.perform(get("/api/public/availability?serviceId=sunrise-dental-service-1&from=" +
                        from + "&to=" + to).header("Host", "sunrise-dental.localhost"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> slots = JsonPath.read(availability, "$[*]");
        Map<String, Object> slot = slots.getFirst();
        LocalDate appointmentDate = Instant.parse(slot.get("startsAt").toString())
                .atZone(ZoneId.of("Australia/Sydney")).toLocalDate();
        String booking = mockMvc.perform(post("/api/public/appointments").header("Host", "sunrise-dental.localhost")
                        .contentType("application/json").content(bookingJson("sunrise-dental-service-1", slot)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = tokenFrom(booking);

        mockMvc.perform(post("/api/public/manage/" + token + "/cancel").header("Host", "city-physio.localhost"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/availability?serviceId=sunrise-dental-service-1&from=" + appointmentDate +
                        "&to=" + appointmentDate)
                        .header("Host", "city-physio.localhost"))
                .andExpect(status().isNotFound());
    }

    private String bookingJson(String serviceId, Map<String, Object> slot) {
        return "{\"serviceId\":\"" + serviceId + "\",\"providerId\":\"" + slot.get("providerId") +
                "\",\"startsAt\":\"" + slot.get("startsAt") + "\",\"patient\":{" +
                "\"name\":\"Test Patient\",\"phone\":\"0400000000\",\"email\":\"patient@example.test\",\"smsConsent\":false}}";
    }

    private String tokenFrom(String responseJson) {
        return JsonPath.read(responseJson, "$.manageUrl").toString().replaceAll("^.*/", "");
    }
}
