package com.brinza.notary.controller.admin;

import com.brinza.notary.config.TotpAuthenticationFilter;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Renders the TOTP code page. The POST is handled by {@link TotpAuthenticationFilter}; this page is
 * {@code permitAll} in SecurityConfig, so who may see it is decided here.
 */
@Controller
public class TotpLoginController {

    @GetMapping(TotpAuthenticationFilter.TOTP_LOGIN_URL)
    public String show(Authentication authentication) {
        if (authentication == null || !TotpAuthenticationFilter.requiresTotp(authentication)) {
            return "redirect:/admin/login";
        }
        if (!TotpAuthenticationFilter.isAwaitingTotp(authentication)) {
            return "redirect:/admin";
        }
        return "admin/login-totp";
    }
}
