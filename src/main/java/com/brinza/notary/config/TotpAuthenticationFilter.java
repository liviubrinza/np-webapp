package com.brinza.notary.config;

import com.brinza.notary.service.TotpService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AbstractAuthenticationProcessingFilter;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

import java.io.IOException;
import java.util.List;

/**
 * Second login step for admins who enabled TOTP: checks the posted code and adds the
 * {@code FACTOR_TOTP} authority. With {@code mfaEnabled}, the base filter merges that authority
 * into the password login already in the session, instead of replacing it.
 *
 * <p>The password step gives such users the {@link #TOTP_REQUIRED_AUTHORITY} marker
 * ({@link AdminUserDetailsService}); {@link SecurityConfig}'s authorization manager factory then
 * requires {@link #TOTP_FACTOR_AUTHORITY} on every admin rule while the marker is present.
 *
 * <p>Deliberately not a {@code @Component}: Boot would register it as a servlet filter for every
 * request, and {@code @WebMvcTest} slices would pull it in. {@link SecurityConfig} builds it.
 */
public class TotpAuthenticationFilter extends AbstractAuthenticationProcessingFilter {

    public static final String TOTP_REQUIRED_AUTHORITY = "TOTP_REQUIRED";
    public static final String TOTP_FACTOR_AUTHORITY = "FACTOR_TOTP";
    public static final String TOTP_LOGIN_URL = "/admin/login/totp";

    // Same reasoning as SecurityConfig's handlers: fixed literals keep SpotBugs'
    // UNVALIDATED_REDIRECT check quiet.
    private static final SimpleUrlAuthenticationFailureHandler REJECTED_HANDLER =
            new SimpleUrlAuthenticationFailureHandler(TOTP_LOGIN_URL + "?error");
    private static final SimpleUrlAuthenticationFailureHandler LOCKED_HANDLER =
            new SimpleUrlAuthenticationFailureHandler("/admin/login?locked");
    private static final SimpleUrlAuthenticationFailureHandler NO_PENDING_LOGIN_HANDLER =
            new SimpleUrlAuthenticationFailureHandler("/admin/login");

    private final ObjectProvider<TotpService> totpService;

    public TotpAuthenticationFilter(ObjectProvider<TotpService> totpService, ApplicationEventPublisher eventPublisher) {
        super(PathPatternRequestMatcher.pathPattern(HttpMethod.POST, TOTP_LOGIN_URL));
        this.totpService = totpService;
        setMfaEnabled(true);
        setApplicationEventPublisher(eventPublisher);
        setSessionAuthenticationStrategy(new ChangeSessionIdAuthenticationStrategy());
        setSecurityContextRepository(new DelegatingSecurityContextRepository(
                new RequestAttributeSecurityContextRepository(), new HttpSessionSecurityContextRepository()));
        SavedRequestAwareAuthenticationSuccessHandler successHandler = new SavedRequestAwareAuthenticationSuccessHandler();
        successHandler.setDefaultTargetUrl("/admin");
        setAuthenticationSuccessHandler(successHandler);
        setAuthenticationFailureHandler(this::onFailure);
    }

    /** True for a user who enabled TOTP (whether or not they've passed the TOTP step yet). */
    public static boolean requiresTotp(Authentication authentication) {
        return hasAuthority(authentication, TOTP_REQUIRED_AUTHORITY);
    }

    /** True between the password step and the TOTP step. */
    public static boolean isAwaitingTotp(Authentication authentication) {
        return requiresTotp(authentication) && !hasAuthority(authentication, TOTP_FACTOR_AUTHORITY);
    }

    private static boolean hasAuthority(Authentication authentication, String authority) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }

    @Override
    public Authentication attemptAuthentication(HttpServletRequest request, HttpServletResponse response) {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || !current.isAuthenticated() || !requiresTotp(current)) {
            throw new InsufficientAuthenticationException("No password login awaiting a TOTP code");
        }
        return switch (totpService.getObject().verifyLogin(current.getName(), request.getParameter("code"))) {
            case ACCEPTED -> UsernamePasswordAuthenticationToken.authenticated(current.getPrincipal(), null,
                    List.of(FactorGrantedAuthority.fromAuthority(TOTP_FACTOR_AUTHORITY)));
            case LOCKED -> throw new LockedException("Account locked");
            case REJECTED -> throw new BadCredentialsException("Invalid TOTP code");
        };
    }

    // The password step's AuthenticationSuccessEvent is ignored by AdminLoginTracker and
    // LoginAttemptService while the TOTP step is pending, so publish one here, now that the
    // login is complete (authResult is the merged authentication, carrying FACTOR_TOTP).
    @Override
    protected void successfulAuthentication(HttpServletRequest request, HttpServletResponse response,
                                            FilterChain chain, Authentication authResult)
            throws IOException, ServletException {
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new AuthenticationSuccessEvent(authResult));
        }
        super.successfulAuthentication(request, response, chain, authResult);
    }

    private void onFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException, ServletException {
        if (exception instanceof LockedException) {
            // End the half-finished login entirely, so the locked account can't keep guessing.
            new SecurityContextLogoutHandler().logout(request, response, null);
            LOCKED_HANDLER.onAuthenticationFailure(request, response, exception);
        } else if (exception instanceof InsufficientAuthenticationException) {
            NO_PENDING_LOGIN_HANDLER.onAuthenticationFailure(request, response, exception);
        } else {
            REJECTED_HANDLER.onAuthenticationFailure(request, response, exception);
        }
    }
}
