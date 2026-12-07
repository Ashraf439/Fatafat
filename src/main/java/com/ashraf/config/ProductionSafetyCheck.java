package com.ashraf.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Refuses to start under the prod profile when a setting that's only acceptable locally slipped
 * through: a weak or placeholder JWT key, emailed links written to the log, non-secure cookies,
 * or localhost URLs. Failing at boot is far cheaper than finding out from a breach.
 */
@Component
@Profile("prod")
public class ProductionSafetyCheck {

    private static final int MIN_JWT_SECRET_BYTES = 32;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${app.dev.log-links:false}")
    private boolean logLinks;

    @Value("${cookie.secure:true}")
    private boolean cookieSecure;

    @Value("${cors.allowed-origins}")
    private String allowedOrigins;

    @Value("${app.backend-url}")
    private String backendUrl;

    @Value("${frontend.customer-url}")
    private String customerUrl;

    @Value("${frontend.restaurant-url}")
    private String restaurantUrl;

    @Value("${frontend.rider-url}")
    private String riderUrl;

    @PostConstruct
    void verify() {
        List<String> problems = new ArrayList<>();

        String secret = jwtSecret == null ? "" : jwtSecret.trim();
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_JWT_SECRET_BYTES) {
            problems.add("JWT_SECRET must be at least " + MIN_JWT_SECRET_BYTES + " bytes of random data");
        }
        String lower = secret.toLowerCase(Locale.ROOT);
        if (lower.contains("change") || lower.contains("secret") || lower.contains("example")) {
            problems.add("JWT_SECRET looks like a placeholder");
        }
        if (logLinks) problems.add("app.dev.log-links must be false (it writes password-reset links to the log)");
        if (!cookieSecure) problems.add("cookie.secure must be true");

        for (String[] url : new String[][]{
                {"CORS_ALLOWED_ORIGINS", allowedOrigins}, {"BACKEND_URL", backendUrl},
                {"FRONTEND_CUSTOMER_URL", customerUrl}, {"FRONTEND_RESTAURANT_URL", restaurantUrl},
                {"FRONTEND_RIDER_URL", riderUrl}}) {
            String v = url[1] == null ? "" : url[1].toLowerCase(Locale.ROOT);
            if (v.contains("localhost") || v.contains("127.0.0.1")) {
                problems.add(url[0] + " points at localhost");
            } else if (v.contains("http://")) {
                problems.add(url[0] + " must use https (secure cookies and the rider PWA need it)");
            }
        }

        if (!problems.isEmpty()) {
            throw new IllegalStateException("Unsafe production configuration:\n - " + String.join("\n - ", problems));
        }
    }
}
