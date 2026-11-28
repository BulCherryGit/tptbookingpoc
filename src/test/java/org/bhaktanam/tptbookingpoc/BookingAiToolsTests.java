package org.bhaktanam.tptbookingpoc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingAiToolsTests {
    private final BookingService bookingService = mock(BookingService.class);
    private final BookingAiTools tools = new BookingAiTools(bookingService);

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void earliestAvailabilityUsesClinicLocalDateAndSearchesThirtyDays() {
        TenantContext.set(new TenantContext.Tenant("clinic-id", "city-physio", "City Physio",
                "Australia/Sydney", "#000000", "address", "phone", "description"));
        LocalDate today = LocalDate.now(ZoneId.of("Australia/Sydney"));
        BookingService.SlotView slot = new BookingService.SlotView(
                today.atTime(10, 0).atZone(ZoneId.of("Australia/Sydney")).toInstant(), "provider-id", "Provider");
        when(bookingService.availability("physio-service", today, today.plusDays(29), null,
                null, null, null))
                .thenReturn(List.of(slot));

        assertEquals(
                new BookingAiTools.AvailabilityResult(
                        today,
                        today.plusDays(29),
                        "Australia/Sydney",
                        null,
                        null,
                        null,
                        1,
                        List.of(new BookingAiTools.DailyAvailability(
                                today,
                                today.getDayOfWeek(),
                                1,
                                List.of(new BookingAiTools.SlotSuggestion(LocalTime.of(10, 0), "Provider"))))),
                tools.findEarliestAvailableTimes("physio-service", null, null, null));
        verify(bookingService).availability("physio-service", today, today.plusDays(29), null,
                null, null, null);
    }

    @Test
    void requestedRangeGroupsAllOptionsByClinicLocalDateAndLimitsOnlyExamples() {
        TenantContext.set(new TenantContext.Tenant("clinic-id", "city-physio", "City Physio",
                "Australia/Sydney", "#000000", "address", "phone", "description"));
        LocalDate from = LocalDate.of(2026, 12, 5);
        LocalDate to = LocalDate.of(2026, 12, 10);
        List<BookingService.SlotView> slots = List.of(
                new BookingService.SlotView(
                        Instant.parse("2026-12-06T22:00:00Z"), "provider-1", "Dr Maya Chen"),
                new BookingService.SlotView(
                        Instant.parse("2026-12-06T22:15:00Z"), "provider-2", "Dr Oliver Reed"),
                new BookingService.SlotView(
                        Instant.parse("2026-12-06T22:30:00Z"), "provider-1", "Dr Maya Chen"),
                new BookingService.SlotView(
                        Instant.parse("2026-12-06T22:45:00Z"), "provider-2", "Dr Oliver Reed"),
                new BookingService.SlotView(
                        Instant.parse("2026-12-06T23:00:00Z"), "provider-1", "Dr Maya Chen"),
                new BookingService.SlotView(
                        Instant.parse("2026-12-06T23:15:00Z"), "provider-2", "Dr Oliver Reed"));
        when(bookingService.availability("dental-service", from, to, null, null, null, null)).thenReturn(slots);

        BookingAiTools.AvailabilityResult result =
                tools.findAvailableTimes("dental-service", from, to, null, null, null);

        assertEquals(from, result.from());
        assertEquals(to, result.to());
        assertEquals("Australia/Sydney", result.timezone());
        assertNull(result.dayOfWeek());
        assertEquals(6, result.availableOptions());
        assertEquals(1, result.datesWithAvailability().size());

        BookingAiTools.DailyAvailability date = result.datesWithAvailability().getFirst();
        assertEquals(LocalDate.of(2026, 12, 7), date.date());
        assertEquals(DayOfWeek.MONDAY, date.dayOfWeek());
        assertEquals(6, date.availableOptions());
        assertEquals(5, date.sampleTimes().size());
        assertEquals(LocalTime.of(9, 0), date.sampleTimes().getFirst().time());
        assertEquals("Dr Maya Chen", date.sampleTimes().getFirst().providerName());
        verify(bookingService).availability("dental-service", from, to, null, null, null, null);
    }

    @Test
    void requestedWeekdayAndTimeFiltersArePassedToBookingService() {
        TenantContext.set(new TenantContext.Tenant("clinic-id", "city-physio", "City Physio",
                "Australia/Sydney", "#000000", "address", "phone", "description"));
        LocalDate from = LocalDate.of(2026, 12, 5);
        LocalDate to = LocalDate.of(2026, 12, 10);
        LocalTime afterTime = LocalTime.of(11, 0);
        LocalTime beforeTime = LocalTime.of(16, 0);
        when(bookingService.availability("dental-service", from, to, null, DayOfWeek.SUNDAY,
                afterTime, beforeTime)).thenReturn(List.of());

        BookingAiTools.AvailabilityResult result = tools.findAvailableTimes(
                "dental-service", from, to, DayOfWeek.SUNDAY, afterTime, beforeTime);

        assertEquals(DayOfWeek.SUNDAY, result.dayOfWeek());
        assertEquals(afterTime, result.afterTime());
        assertEquals(beforeTime, result.beforeTime());
        assertEquals(0, result.availableOptions());
        assertEquals(List.of(), result.datesWithAvailability());
        verify(bookingService).availability("dental-service", from, to, null, DayOfWeek.SUNDAY,
                afterTime, beforeTime);
    }
}
