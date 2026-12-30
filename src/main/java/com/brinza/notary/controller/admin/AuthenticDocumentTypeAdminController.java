package com.brinza.notary.controller.admin;

import com.brinza.notary.service.AdminActivityLogger;
import com.brinza.notary.service.AuthenticNumberService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Configurare &gt; Autentice: the document types that get their own counter in Utilitare &gt; Număr
 * autentic. Open to ADMIN and TECHNICIAN.
 */
@Controller
@RequestMapping("/admin/settings/authentic-numbers")
public class AuthenticDocumentTypeAdminController {

    private static final Logger log = LoggerFactory.getLogger(AuthenticDocumentTypeAdminController.class);
    private static final String REDIRECT = "redirect:/admin/settings/authentic-numbers";

    private final AuthenticNumberService authenticNumberService;
    private final AdminActivityLogger adminActivityLogger;

    public AuthenticDocumentTypeAdminController(AuthenticNumberService authenticNumberService,
                                                AdminActivityLogger adminActivityLogger) {
        this.authenticNumberService = authenticNumberService;
        this.adminActivityLogger = adminActivityLogger;
    }

    @GetMapping
    public String show(Model model) {
        model.addAttribute("documentTypes", authenticNumberService.listDocumentTypes());
        return "admin/settings/authentic-numbers";
    }

    @PostMapping
    public String add(@RequestParam(defaultValue = "") String name, RedirectAttributes redirectAttributes) {
        try {
            String added = authenticNumberService.addDocumentType(name).getName();
            adminActivityLogger.log("Adăugat tip de document autentic \"" + added + "\"");
            redirectAttributes.addFlashAttribute("success", "Tipul de document a fost adăugat.");
        } catch (IllegalArgumentException e) {
            log.debug("Authentic document type rejected: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return REDIRECT;
    }

    @PostMapping("/{id}")
    public String rename(@PathVariable Long id, @RequestParam(defaultValue = "") String name,
                         RedirectAttributes redirectAttributes) {
        try {
            authenticNumberService.renameDocumentType(id, name);
            adminActivityLogger.log("Redenumit tipul de document autentic #" + id + " în \"" + name.strip() + "\"");
            redirectAttributes.addFlashAttribute("success", "Tipul de document a fost salvat.");
        } catch (IllegalArgumentException e) {
            log.debug("Authentic document type rename rejected: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return REDIRECT;
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            authenticNumberService.deleteDocumentType(id);
            adminActivityLogger.log("Șters tipul de document autentic #" + id);
            redirectAttributes.addFlashAttribute("success", "Tipul de document a fost șters.");
        } catch (IllegalArgumentException e) {
            log.debug("Authentic document type delete rejected: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return REDIRECT;
    }
}
