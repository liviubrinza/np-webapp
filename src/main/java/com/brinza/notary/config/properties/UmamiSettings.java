package com.brinza.notary.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

/**
 * {@code app.analytics.umami.*} - where the public pages load the Umami tracker from and which
 * Umami website they report to. Tracking is on only when both are set: {@code scriptUrl} is the
 * browser-facing URL (the visitor's browser fetches it and posts events back to the same origin),
 * {@code websiteId} is the ID Umami shows after the site is added in its own UI.
 */
@ConfigurationProperties(prefix = "app.analytics.umami")
public record UmamiSettings(String scriptUrl, String websiteId) {

    public boolean enabled() {
        return scriptUrl != null && !scriptUrl.isBlank() && websiteId != null && !websiteId.isBlank();
    }

    /** Scheme + host + port of {@link #scriptUrl()}, for the CSP's script-src/connect-src. */
    public String origin() {
        URI uri = URI.create(scriptUrl.trim());
        return uri.getScheme() + "://" + uri.getRawAuthority();
    }
}
