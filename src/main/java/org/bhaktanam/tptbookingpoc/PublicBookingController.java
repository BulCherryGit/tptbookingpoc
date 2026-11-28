package org.bhaktanam.tptbookingpoc;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
public class PublicBookingController {
    private final BookingService bookingService;

    public PublicBookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @GetMapping("/api/public/clinics")
    public List<BookingService.PortalClinicView> clinics() {
        return bookingService.clinics();
    }

    @GetMapping({"/api/public/clinic-info", "/c/{slug}/api/public/clinic-info"})
    public BookingService.ClinicView clinicInfo() {
        return bookingService.clinic();
    }

    @GetMapping({"/api/public/services", "/c/{slug}/api/public/services"})
    public List<BookingService.ServiceView> services() {
        return bookingService.services();
    }

    @GetMapping({"/api/public/availability", "/c/{slug}/api/public/availability"})
    public List<BookingService.SlotView> availability(@RequestParam String serviceId,
                                                       @RequestParam LocalDate from,
                                                       @RequestParam LocalDate to,
                                                       @RequestParam(required = false) String providerId) {
        return bookingService.availability(serviceId, from, to, providerId);
    }

    @PostMapping({"/api/public/appointments", "/c/{slug}/api/public/appointments"})
    public BookingService.BookingView book(@RequestBody BookingService.BookingRequest request,
                                            HttpServletRequest servletRequest) {
        BookingService.BookingView booking = bookingService.book(request);
        return new BookingService.BookingView(booking.appointmentId(), booking.status(), booking.startsAt(),
                booking.endsAt(), booking.serviceName(), booking.providerName(),
                origin(servletRequest) + booking.manageUrl());
    }

    @GetMapping(value = {"/api/public/manage/{token}", "/c/{slug}/api/public/manage/{token}"},
            produces = MediaType.TEXT_HTML_VALUE)
    public String managePage(@PathVariable String token, HttpServletRequest request) {
        BookingService.ManageView appointment = bookingService.appointmentForManageLink(token);
        String details = escapeHtml(appointment.serviceName()) + " with " + escapeHtml(appointment.providerName()) +
                " at " + escapeHtml(appointment.startsAt().toString());
        String pathPrefix = request.getRequestURI().startsWith("/c/") ? "/c/" + TenantContext.get().slug() : "";
        String managePath = pathPrefix + "/api/public/manage/" + token;
        String actions = "BOOKED".equals(appointment.status())
                ? "<form method=\"post\" action=\"" + managePath + "/confirm\"><button>Confirm</button></form>" +
                "<form method=\"post\" action=\"" + managePath + "/cancel?reason=Patient%20request\"><button>Cancel appointment</button></form>"
                : "<p>Status: " + escapeHtml(appointment.status()) + "</p>";
        return "<!doctype html><html lang=\"en\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<title>Manage appointment</title><main><h1>Manage your appointment</h1><p>" + details + "</p>" +
                actions + "</main></html>";
    }

    @PostMapping({"/api/public/manage/{token}/confirm", "/c/{slug}/api/public/manage/{token}/confirm"})
    public BookingService.ManageView confirm(@PathVariable String token) {
        return bookingService.confirm(token);
    }

    @PostMapping({"/api/public/manage/{token}/cancel", "/c/{slug}/api/public/manage/{token}/cancel"})
    public BookingService.ManageView cancel(@PathVariable String token,
                                             @RequestParam(required = false) String reason) {
        return bookingService.cancel(token, reason);
    }

    private String origin(HttpServletRequest request) {
        String scheme = request.getScheme();
        StringBuilder origin = new StringBuilder(scheme).append("://").append(request.getServerName());
        int port = request.getServerPort();
        if (!("http".equalsIgnoreCase(scheme) && port == 80) &&
                !("https".equalsIgnoreCase(scheme) && port == 443)) {
            origin.append(':').append(port);
        }
        if (request.getRequestURI().startsWith("/c/")) {
            origin.append("/c/").append(TenantContext.get().slug());
        }
        return origin.toString();
    }

    private String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
