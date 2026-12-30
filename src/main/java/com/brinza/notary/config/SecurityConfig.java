package com.brinza.notary.config;

import com.brinza.notary.config.properties.UmamiSettings;
import com.brinza.notary.service.TotpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authorization.AuthorizationManagerFactories;
import org.springframework.security.authorization.AuthorizationManagerFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ContentSecurityPolicyHeaderWriter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;

@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    // H2 console's own UI relies on inline scripts/styles and framing that a strict CSP would
    // break, and it's a dev-only tool anyway (see the CSRF exemption below), so it's excluded
    // rather than loosened for everyone.
    // The Umami origin (if tracking is configured, see UmamiSettings) is added to script-src
    // (the tracker script) and connect-src (the events it posts back to the same origin).
    static String cspDirectives(UmamiSettings umami) {
        String umamiOrigin = umami != null && umami.enabled() ? " " + umami.origin() : "";
        return String.join("; ",
                "default-src 'self'",
                // 'unsafe-inline' is still needed for script-src/style-src: templates carry inline
                // <script th:inline="javascript"> blocks (map/calendar/chart init) and Bootstrap/Google
                // Fonts inject inline styles. Tightening this to a nonce-based policy is follow-up work.
                "script-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net" + umamiOrigin,
                "style-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net https://fonts.googleapis.com",
                "font-src 'self' https://fonts.gstatic.com",
                "img-src 'self' data: https://cdn.jsdelivr.net https://*.tile.openstreetmap.org",
                "connect-src 'self'" + umamiOrigin,
                "object-src 'none'",
                "base-uri 'self'",
                "frame-ancestors 'self'",
                "form-action 'self'");
    }

    // Delegating to Spring Security's own handler (rather than a raw response.sendRedirect(...))
    // keeps the redirect target a plain literal, with no HttpServletRequest-derived value in the
    // call - a manual sendRedirect built from request data trips SpotBugs/find-security-bugs'
    // UNVALIDATED_REDIRECT check even when, as here, the value is actually a hardcoded constant.
    private static final SimpleUrlAuthenticationFailureHandler LOCKED_FAILURE_HANDLER =
            new SimpleUrlAuthenticationFailureHandler("/admin/login?locked");
    private static final SimpleUrlAuthenticationFailureHandler DEFAULT_FAILURE_HANDLER =
            new SimpleUrlAuthenticationFailureHandler("/admin/login?error");

    @Bean
    public PasswordEncoder passwordEncoder() {
        log.info("passwordEncoder called");
        return new BCryptPasswordEncoder();
    }

    // Opt-in TOTP (Spring Security 7 multi-factor support): every role/authenticated rule below
    // additionally requires FACTOR_TOTP, but only for users carrying the TOTP_REQUIRED marker,
    // i.e. those who enabled it on their Profile page. Everyone else is unaffected. permitAll()
    // rules aren't wrapped, which is what keeps the TOTP page itself reachable.
    @Bean
    public AuthorizationManagerFactory<Object> authorizationManagerFactory() {
        return AuthorizationManagerFactories.multiFactor()
                .requireFactors(TotpAuthenticationFilter.TOTP_FACTOR_AUTHORITY)
                .when(TotpAuthenticationFilter::requiresTotp)
                .build();
    }

    // ObjectProvider, not TotpService directly: the @WebMvcTest slices import this class but not
    // the service layer, so the lookup is deferred to the (rare) TOTP POST itself. UmamiSettings
    // likewise: absent in those slices, which then simply get the CSP without an Umami origin.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectProvider<TotpService> totpService,
                                                   ObjectProvider<UmamiSettings> umamiSettings,
                                                   ApplicationEventPublisher eventPublisher) throws Exception {
        http.csrf(csrf -> csrf.ignoringRequestMatchers("/h2-console/**"))
                .headers(headers -> headers
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin)
                        .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                                new NegatedRequestMatcher(PathPatternRequestMatcher.pathPattern("/h2-console/**")),
                                new ContentSecurityPolicyHeaderWriter(cspDirectives(umamiSettings.getIfAvailable())))))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/h2-console/**").permitAll()
                        .requestMatchers("/admin/login", TotpAuthenticationFilter.TOTP_LOGIN_URL).permitAll()
                        // UTILIZATOR (day-to-day staff) gets Calendar (plain authenticated(), below),
                        // Programări and Utilitare - and nothing under statistics/settings/users.
                        .requestMatchers("/admin/appointments/**").hasAnyRole("ADMIN", "TECHNICIAN", "UTILIZATOR")
                        // Exact match, evaluated before the "/admin/statistics/**" rule below: the
                        // Requests (Cereri) tab is open to both roles, every other statistics tab
                        // (activity/logs) stays TECHNICIAN-only.
                        .requestMatchers("/admin/statistics").hasAnyRole("ADMIN", "TECHNICIAN")
                        // Same exact-match-before-wildcard pattern as the statistics rule above: the
                        // Configurare page's Notificare, Onorarii and Autentice tabs are open to both roles,
                        // but every other /admin/settings/** endpoint (Sistem, Servicii) stays TECHNICIAN-only.
                        .requestMatchers("/admin/settings/notification", "/admin/settings/fees", "/admin/settings/fees/**",
                                "/admin/settings/authentic-numbers", "/admin/settings/authentic-numbers/**")
                        .hasAnyRole("ADMIN", "TECHNICIAN")
                        .requestMatchers("/admin/utilities/**").hasAnyRole("ADMIN", "TECHNICIAN", "UTILIZATOR")
                        .requestMatchers("/admin/statistics/**", "/admin/users/**", "/admin/settings/**").hasRole("TECHNICIAN")
                        .requestMatchers("/admin/**").authenticated()
                        .anyRequest().permitAll()
                )
                .formLogin(form -> form
                        .loginPage("/admin/login")
                        .loginProcessingUrl("/admin/login")
                        .defaultSuccessUrl("/admin", true)
                        // A locked account gets its own query param/message (surfaced on
                        // login.html) rather than the generic wrong-credentials one, per explicit
                        // request - note this does mean a locked username is now distinguishable
                        // from a merely-wrong-password one.
                        .failureHandler((request, response, exception) -> {
                            var handler = exception instanceof LockedException
                                    ? LOCKED_FAILURE_HANDLER
                                    : DEFAULT_FAILURE_HANDLER;
                            handler.onAuthenticationFailure(request, response, exception);
                        })
                        .permitAll()
                )
                // A password-authenticated user missing the TOTP factor goes to the code page
                // (the request is saved and replayed after the code is accepted).
                .exceptionHandling(exceptions -> exceptions.defaultDeniedHandlerForMissingAuthority(
                        new LoginUrlAuthenticationEntryPoint(TotpAuthenticationFilter.TOTP_LOGIN_URL),
                        TotpAuthenticationFilter.TOTP_FACTOR_AUTHORITY))
                .addFilterAfter(new TotpAuthenticationFilter(totpService, eventPublisher),
                        UsernamePasswordAuthenticationFilter.class)
                .logout(logout -> logout
                        .logoutUrl("/admin/logout")
                        .logoutSuccessUrl("/admin/login?logout")
                        .permitAll()
                );
        log.debug("Security filter chain configured");
        return http.build();
    }
}
