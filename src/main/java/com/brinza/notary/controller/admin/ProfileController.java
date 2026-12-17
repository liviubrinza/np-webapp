package com.brinza.notary.controller.admin;

import com.brinza.notary.domain.AdminTheme;
import com.brinza.notary.dto.ChangePasswordForm;
import com.brinza.notary.service.AdminActivityLogger;
import com.brinza.notary.service.ProfileService;
import com.brinza.notary.service.Totp;
import com.brinza.notary.service.TotpService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin/profile")
public class ProfileController {

    private static final Logger log = LoggerFactory.getLogger(ProfileController.class);

    // The not-yet-confirmed secret lives only in the session until a valid code confirms it.
    public static final String PENDING_TOTP_SECRET = "pendingTotpSecret";

    private final ProfileService profileService;
    private final AdminActivityLogger adminActivityLogger;
    private final TotpService totpService;

    public ProfileController(ProfileService profileService, AdminActivityLogger adminActivityLogger,
                             TotpService totpService) {
        this.profileService = profileService;
        this.adminActivityLogger = adminActivityLogger;
        this.totpService = totpService;
    }

    @ModelAttribute("totpEnabled")
    public boolean totpEnabled(Authentication authentication) {
        return totpService.isEnabled(authentication.getName());
    }

    @ModelAttribute("themes")
    public AdminTheme[] themes() {
        return AdminTheme.values();
    }

    @ModelAttribute("theme")
    public AdminTheme theme(Authentication authentication) {
        return profileService.getTheme(authentication.getName());
    }

    @GetMapping
    public String show(Authentication authentication, Model model) {
        model.addAttribute("username", authentication.getName());
        model.addAttribute("fullName", profileService.getFullName(authentication.getName()));
        model.addAttribute("changePasswordForm", new ChangePasswordForm());
        return "admin/profile";
    }

    @PostMapping("/theme")
    public String changeTheme(@RequestParam AdminTheme theme,
                              Authentication authentication,
                              RedirectAttributes redirectAttributes) {
        profileService.changeTheme(authentication.getName(), theme);
        adminActivityLogger.log("Changed own theme to " + theme);
        redirectAttributes.addFlashAttribute("success", "Tema a fost actualizată.");
        return "redirect:/admin/profile";
    }

    @GetMapping("/totp")
    public String showTotpSetup(Authentication authentication, HttpSession session, Model model) {
        if (totpService.isEnabled(authentication.getName())) {
            return "redirect:/admin/profile";
        }
        String secret = (String) session.getAttribute(PENDING_TOTP_SECRET);
        if (secret == null) {
            secret = Totp.generateSecret();
            session.setAttribute(PENDING_TOTP_SECRET, secret);
        }
        model.addAttribute("enrollment", totpService.newEnrollment(authentication.getName(), secret));
        return "admin/profile-totp";
    }

    @PostMapping("/totp/enable")
    public String enableTotp(@RequestParam String code, Authentication authentication, HttpSession session,
                             RedirectAttributes redirectAttributes) {
        String secret = (String) session.getAttribute(PENDING_TOTP_SECRET);
        if (secret == null) {
            return "redirect:/admin/profile/totp";
        }
        try {
            totpService.enable(authentication.getName(), secret, code);
        } catch (IllegalArgumentException e) {
            log.debug("Could not enable TOTP for username={}: {}", authentication.getName(), e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/profile/totp";
        }
        session.removeAttribute(PENDING_TOTP_SECRET);
        adminActivityLogger.log("Enabled own two-factor authentication");
        redirectAttributes.addFlashAttribute("success",
                "Autentificarea în doi pași a fost activată. Va fi cerută la următoarea autentificare.");
        return "redirect:/admin/profile";
    }

    @PostMapping("/totp/disable")
    public String disableTotp(@RequestParam String code, Authentication authentication,
                              RedirectAttributes redirectAttributes) {
        try {
            totpService.disable(authentication.getName(), code);
        } catch (IllegalArgumentException e) {
            log.debug("Could not disable TOTP for username={}: {}", authentication.getName(), e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/profile";
        }
        adminActivityLogger.log("Disabled own two-factor authentication");
        redirectAttributes.addFlashAttribute("success", "Autentificarea în doi pași a fost dezactivată.");
        return "redirect:/admin/profile";
    }

    @PostMapping("/password")
    public String changePassword(@Valid @ModelAttribute("changePasswordForm") ChangePasswordForm form,
                                  BindingResult bindingResult,
                                  Authentication authentication,
                                  Model model,
                                  RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            log.debug("Change-password form has {} validation error(s)", bindingResult.getErrorCount());
            model.addAttribute("username", authentication.getName());
            model.addAttribute("fullName", profileService.getFullName(authentication.getName()));
            model.addAttribute("openPasswordModal", true);
            return "admin/profile";
        }
        try {
            profileService.changePassword(authentication.getName(), form.getCurrentPassword(), form.getNewPassword());
            adminActivityLogger.log("Changed own password");
        } catch (IllegalArgumentException e) {
            log.debug("Could not change password for username={}: {}", authentication.getName(), e.getMessage());
            model.addAttribute("username", authentication.getName());
            model.addAttribute("fullName", profileService.getFullName(authentication.getName()));
            model.addAttribute("passwordError", e.getMessage());
            model.addAttribute("openPasswordModal", true);
            return "admin/profile";
        }
        redirectAttributes.addFlashAttribute("success", "Parolă actualizată cu succes.");
        return "redirect:/admin/profile";
    }
}
