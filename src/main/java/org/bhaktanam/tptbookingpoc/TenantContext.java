package org.bhaktanam.tptbookingpoc;

public final class TenantContext {
    private static final ThreadLocal<Tenant> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static Tenant get() {
        Tenant tenant = CURRENT.get();
        if (tenant == null) {
            throw new IllegalStateException("No clinic tenant is active for this request");
        }
        return tenant;
    }

    static void set(Tenant tenant) {
        CURRENT.set(tenant);
    }

    static void clear() {
        CURRENT.remove();
    }

    public record Tenant(String id, String slug, String name, String timezone, String accentColor,
                         String address, String phone, String description) {
    }
}
