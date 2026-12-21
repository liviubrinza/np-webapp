package com.brinza.notary.controller.admin;

import com.brinza.notary.dto.AuthenticNumberReservationForm;
import com.brinza.notary.service.AdminActivityLogger;
import com.brinza.notary.service.AuthenticNumberService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.UncheckedIOException;

/**
 * Utilitare &gt; Număr autentic. Rezervă locks the type ({@code /lock}) and reopens the page with the
 * pop-up ({@code ?reserve=<id>}); the pop-up then either completes ({@code /reserve}) or cancels
 * ({@code /release}) the reservation.
 */
@Controller
@RequestMapping("/admin/utilities/authentic-numbers")
public class AuthenticNumberAdminController {

    private static final Logger log = LoggerFactory.getLogger(AuthenticNumberAdminController.class);
    private static final String REDIRECT = "redirect:/admin/utilities/authentic-numbers";
    private static final String FORM = "reservationForm";

    private final AuthenticNumberService authenticNumberService;
    private final AdminActivityLogger adminActivityLogger;

    public AuthenticNumberAdminController(AuthenticNumberService authenticNumberService,
                                          AdminActivityLogger adminActivityLogger) {
        this.authenticNumberService = authenticNumberService;
        this.adminActivityLogger = adminActivityLogger;
    }

    @GetMapping
    public String show(@RequestParam(required = false) Long reserve, Authentication authentication, Model model) {
        model.addAttribute("rows", authenticNumberService.listRows(authentication.getName()));
        if (reserve != null) {
            authenticNumberService.findOwnReservation(reserve, authentication.getName())
                    .ifPresent(reservation -> model.addAttribute("reservation", reservation));
        }
        if (!model.containsAttribute(FORM)) {
            model.addAttribute(FORM, new AuthenticNumberReservationForm());
        }
        return "admin/utilities/authentic-numbers";
    }

    @PostMapping("/{id}/lock")
    public String lock(@PathVariable Long id, Authentication authentication, RedirectAttributes redirectAttributes) {
        try {
            authenticNumberService.lock(id, authentication.getName());
            redirectAttributes.addAttribute("reserve", id);
        } catch (IllegalStateException e) {
            log.debug("Authentic number lock refused: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return REDIRECT;
    }

    @PostMapping("/{id}/release")
    public String release(@PathVariable Long id, Authentication authentication) {
        authenticNumberService.release(id, authentication.getName());
        return REDIRECT;
    }

    @PostMapping("/{id}/reserve")
    public String reserve(@PathVariable Long id, @Valid @ModelAttribute(FORM) AuthenticNumberReservationForm form,
                          BindingResult bindingResult, Authentication authentication,
                          RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute(FORM, form);
            redirectAttributes.addFlashAttribute("reservationErrors", bindingResult.getAllErrors().stream()
                    .map(DefaultMessageSourceResolvable::getDefaultMessage)
                    .distinct()
                    .toList());
            redirectAttributes.addAttribute("reserve", id);
            return REDIRECT;
        }
        try {
            int number = authenticNumberService.reserve(id, authentication.getName(), form.getClientName(), form.getCnp());
            adminActivityLogger.log("Rezervat numărul autentic " + number + " (tip de document #" + id + ")");
            redirectAttributes.addFlashAttribute("success", "Numărul " + number + " a fost rezervat.");
        } catch (IllegalStateException e) {
            log.debug("Authentic number reservation refused: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        } catch (UncheckedIOException e) {
            log.error("Authentic number file could not be written", e);
            redirectAttributes.addFlashAttribute("error",
                    "Rezervarea nu a putut fi salvată în fișier. Numărul nu a fost rezervat; încercați din nou.");
        }
        return REDIRECT;
    }
}
