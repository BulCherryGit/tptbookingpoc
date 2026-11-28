package org.bhaktanam.tptbookingpoc;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class BookingAiTools {
    private static final int MAX_SUGGESTIONS_PER_DAY = 5;
    private static final Logger LOGGER = LoggerFactory.getLogger(BookingAiTools.class);

    private final BookingService bookingService;

    public BookingAiTools(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Tool(description = "Get this clinic's name, contact details, timezone, and active services.")
    public ClinicInformation getClinicInformation() {
        BookingService.ClinicView clinic = bookingService.clinic();
        ClinicInformation information = new ClinicInformation(clinic.name(), clinic.address(), clinic.phone(), clinic.timezone(),
                clinic.description(), bookingService.services());
        LOGGER.info("AI tool completed: tool=getClinicInformation, clinic={}, servicesReturned={}",
                clinic.slug(), information.services().size());
        return information;
    }

    @Tool(description = "Find live appointment availability for a service when the visitor asks for the earliest " +
            "availability, gives no date range, or says any date is fine. Searches from today's date in the clinic's " +
            "timezone through the next 30 calendar days. Apply optional weekday and local time filters exactly. " +
            "afterTime and beforeTime are exclusive boundaries. Results include counts for every matching date and " +
            "up to five example times per date. Use the exact service ID from the clinic service list.")
    public AvailabilityResult findEarliestAvailableTimes(
            @ToolParam(description = "The exact service ID from the clinic's service list") String serviceId,
            @ToolParam(required = false, description = "Requested weekday, such as SUNDAY; omit when none specified")
            DayOfWeek dayOfWeek,
            @ToolParam(required = false, description = "Only include local appointment times strictly after this time, HH:mm")
            LocalTime afterTime,
            @ToolParam(required = false, description = "Only include local appointment times strictly before this time, HH:mm")
            LocalTime beforeTime) {
        TenantContext.Tenant tenant = TenantContext.get();
        LocalDate from = LocalDate.now(ZoneId.of(tenant.timezone()));
        LocalDate to = from.plusDays(29);
        return findAvailability(serviceId, from, to, dayOfWeek, afterTime, beforeTime,
                "findEarliestAvailableTimes");
    }

    @Tool(description = "Find live appointment availability for a clinic service and date range. " +
            "Use this for a visitor's explicitly requested date range. Resolve natural language dates against today's " +
            "date in the clinic timezone, then pass ISO format yyyy-MM-dd dates. The range is inclusive and may cover " +
            "up to 30 calendar dates. Apply optional weekday and local time filters exactly. afterTime and beforeTime " +
            "are exclusive boundaries. Results include counts for every matching date and up to five example times " +
            "per date, all in the clinic's local timezone. Use the exact service ID from the clinic service list.")
    public AvailabilityResult findAvailableTimes(
            @ToolParam(description = "The exact service ID from the clinic's service list") String serviceId,
            @ToolParam(description = "First date to search, ISO yyyy-MM-dd") LocalDate from,
            @ToolParam(description = "Last date to search, ISO yyyy-MM-dd, inclusive; range is at most 30 calendar dates")
            LocalDate to,
            @ToolParam(required = false, description = "Requested weekday, such as SUNDAY; omit when none specified")
            DayOfWeek dayOfWeek,
            @ToolParam(required = false, description = "Only include local appointment times strictly after this time, HH:mm")
            LocalTime afterTime,
            @ToolParam(required = false, description = "Only include local appointment times strictly before this time, HH:mm")
            LocalTime beforeTime) {
        return findAvailability(serviceId, from, to, dayOfWeek, afterTime, beforeTime, "findAvailableTimes");
    }

    private AvailabilityResult findAvailability(String serviceId, LocalDate from, LocalDate to,
                                                DayOfWeek dayOfWeek, LocalTime afterTime, LocalTime beforeTime,
                                                String toolName) {
        TenantContext.Tenant tenant = TenantContext.get();
        ZoneId clinicZone = ZoneId.of(tenant.timezone());
        List<BookingService.SlotView> slots = bookingService.availability(
                serviceId, from, to, null, dayOfWeek, afterTime, beforeTime);

        Map<LocalDate, List<BookingService.SlotView>> slotsByDate = new LinkedHashMap<>();
        for (BookingService.SlotView slot : slots) {
            LocalDate clinicDate = slot.startsAt().atZone(clinicZone).toLocalDate();
            slotsByDate.computeIfAbsent(clinicDate, ignored -> new ArrayList<>()).add(slot);
        }

        List<DailyAvailability> datesWithAvailability = slotsByDate.entrySet().stream()
                .map(entry -> new DailyAvailability(
                        entry.getKey(),
                        entry.getKey().getDayOfWeek(),
                        entry.getValue().size(),
                        entry.getValue().stream()
                                .limit(MAX_SUGGESTIONS_PER_DAY)
                                .map(slot -> new SlotSuggestion(
                                        slot.startsAt().atZone(clinicZone).toLocalTime(),
                                        slot.providerName()))
                                .toList()))
                .toList();
        AvailabilityResult result = new AvailabilityResult(
                from, to, tenant.timezone(), dayOfWeek, afterTime, beforeTime, slots.size(), datesWithAvailability);

        LOGGER.info("AI tool completed: tool={}, clinic={}, serviceId={}, from={}, to={}, weekday={}, afterTime={}, " +
                        "beforeTime={}, availableOptions={}, datesWithAvailability={}",
                toolName, tenant.slug(), serviceId, from, to, dayOfWeek, afterTime, beforeTime,
                result.availableOptions(), datesWithAvailability.size());
        return result;
    }

    public record ClinicInformation(String name, String address, String phone, String timezone, String description,
                                    List<BookingService.ServiceView> services) {
    }

    public record AvailabilityResult(LocalDate from, LocalDate to, String timezone, DayOfWeek dayOfWeek,
                                     LocalTime afterTime, LocalTime beforeTime, int availableOptions,
                                     List<DailyAvailability> datesWithAvailability) {
    }

    public record DailyAvailability(LocalDate date, DayOfWeek dayOfWeek, int availableOptions,
                                    List<SlotSuggestion> sampleTimes) {
    }

    public record SlotSuggestion(LocalTime time, String providerName) {
    }
}
