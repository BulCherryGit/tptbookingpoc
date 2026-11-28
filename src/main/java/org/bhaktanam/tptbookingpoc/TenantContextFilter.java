package org.bhaktanam.tptbookingpoc;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class TenantContextFilter extends OncePerRequestFilter {
    private static final Pattern PATH_TENANT = Pattern.compile("^/c/([a-z0-9-]+)(?:/|$)");

    private final JdbcTemplate jdbcTemplate;
    private final String baseDomain;

    public TenantContextFilter(JdbcTemplate jdbcTemplate,
                               @Value("${app.tenant.base-domain:localhost}") String baseDomain) {
        this.jdbcTemplate = jdbcTemplate;
        this.baseDomain = baseDomain.toLowerCase(Locale.ROOT);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String requestUri = request.getRequestURI();
        return "/h2-console".equals(requestUri) || requestUri.startsWith("/h2-console/") ||
                "/index.html".equals(requestUri) || "/favicon.ico".equals(requestUri) ||
                requestUri.startsWith("/assets/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestUri = request.getRequestURI();
        String host = request.getServerName().toLowerCase(Locale.ROOT);
        if ("/api/public/clinics".equals(requestUri) || "/".equals(requestUri)) {
            filterChain.doFilter(request, response);
            return;
        }

        Optional<String> slug = resolveSlug(request);
        if (slug.isEmpty()) {
            writeNotFound(response);
            return;
        }

        var clinics = jdbcTemplate.query(
                "SELECT id, slug, name, timezone, accent_color, address, phone, description " +
                        "FROM clinics WHERE slug = ? AND active = TRUE",
                (rs, rowNum) -> new TenantContext.Tenant(
                        rs.getString("id"), rs.getString("slug"), rs.getString("name"),
                        rs.getString("timezone"), rs.getString("accent_color"),
                        rs.getString("address"), rs.getString("phone"), rs.getString("description")),
                slug.get());

        if (clinics.isEmpty()) {
            writeNotFound(response);
            return;
        }

        TenantContext.set(clinics.getFirst());
        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private Optional<String> resolveSlug(HttpServletRequest request) {
        Matcher pathMatcher = PATH_TENANT.matcher(request.getRequestURI());
        if (pathMatcher.find()) {
            return Optional.of(pathMatcher.group(1));
        }

        String host = request.getServerName().toLowerCase(Locale.ROOT);
        if (host.equals(baseDomain) || !host.endsWith("." + baseDomain)) {
            return Optional.empty();
        }

        String slug = host.substring(0, host.length() - baseDomain.length() - 1);
        if (slug.isBlank() || slug.contains(".")) {
            return Optional.empty();
        }
        return Optional.of(slug);
    }

    private void writeNotFound(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"error\":\"Clinic not found\"}");
    }
}
