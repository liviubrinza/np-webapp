package com.brinza.notary.controller.admin;

import com.brinza.notary.dto.ActTypeForm;
import com.brinza.notary.dto.FeeGridForm;
import com.brinza.notary.dto.FeeTaxSettingsForm;
import com.brinza.notary.dto.FixedFeeActsForm;
import com.brinza.notary.dto.VatRatesForm;
import com.brinza.notary.service.AdminActivityLogger;
import com.brinza.notary.service.FeeConfigurationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;

/**
 * Saves from the Onorarii tab's "Configurare valori" pop-up. Every action redirects back to the
 * tab with {@code config=<pop-up tab>} (and the act type being edited), so the pop-up reopens in
 * place showing the result; a rejected form is flashed back so the edits aren't lost.
 */
@Controller
@RequestMapping("/admin/utilities/fees/config")
public class FeeConfigurationAdminController {

    private static final Logger log = LoggerFactory.getLogger(FeeConfigurationAdminController.class);
    private static final String REDIRECT = "redirect:/admin/utilities/fees";
    private static final String INVALID_NUMBERS = "Toate valorile trebuie să fie numere sau date valide.";

    private final FeeConfigurationService feeConfigurationService;
    private final AdminActivityLogger adminActivityLogger;

    public FeeConfigurationAdminController(FeeConfigurationService feeConfigurationService,
                                           AdminActivityLogger adminActivityLogger) {
        this.feeConfigurationService = feeConfigurationService;
        this.adminActivityLogger = adminActivityLogger;
    }

    @PostMapping("/act-types")
    public String createActType(@RequestParam(defaultValue = "") String name, RedirectAttributes redirectAttributes) {
        try {
            Long id = feeConfigurationService.createActType(name);
            adminActivityLogger.log("Adăugat tip de act în calculatorul de onorarii");
            redirectAttributes.addFlashAttribute("success", "Tipul de act a fost adăugat. Completați-i grila.");
            return backToActs(redirectAttributes, id);
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return backTo(redirectAttributes, "acts");
        }
    }

    @PostMapping("/act-types/{id}")
    public String updateActType(@PathVariable Long id, @ModelAttribute ActTypeForm form, BindingResult bindingResult,
                                RedirectAttributes redirectAttributes) {
        try {
            requireNoBindingErrors(bindingResult);
            feeConfigurationService.updateActType(id, form);
            adminActivityLogger.log("Actualizat tip de act în calculatorul de onorarii");
            redirectAttributes.addFlashAttribute("success", "Tipul de act a fost salvat.");
        } catch (IllegalArgumentException e) {
            reject(redirectAttributes, e, "actTypeForm", form);
        }
        return backToActs(redirectAttributes, id);
    }

    @PostMapping("/act-types/{id}/delete")
    public String deleteActType(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        feeConfigurationService.deleteActType(id);
        adminActivityLogger.log("Șters tip de act din calculatorul de onorarii");
        redirectAttributes.addFlashAttribute("success", "Tipul de act a fost șters.");
        return backTo(redirectAttributes, "acts");
    }

    @PostMapping("/act-types/{id}/grids")
    public String createGrid(@PathVariable Long id,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveFrom,
                             RedirectAttributes redirectAttributes) {
        try {
            feeConfigurationService.createGrid(id, effectiveFrom);
            adminActivityLogger.log("Adăugat grilă de onorarii");
            redirectAttributes.addFlashAttribute("success", "Grila a fost adăugată, pornind de la cea mai recentă. Ajustați-o și salvați.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return backToActs(redirectAttributes, id);
    }

    @PostMapping("/act-types/{id}/grids/{gridId}")
    public String updateGrid(@PathVariable Long id, @PathVariable Long gridId, @ModelAttribute FeeGridForm form,
                             BindingResult bindingResult, RedirectAttributes redirectAttributes) {
        form.setId(gridId);
        try {
            requireNoBindingErrors(bindingResult);
            List<String> warnings = feeConfigurationService.updateGrid(id, gridId, form);
            adminActivityLogger.log("Actualizat grilă de onorarii");
            redirectAttributes.addFlashAttribute("success", "Grila a fost salvată.");
            redirectAttributes.addFlashAttribute("warnings", warnings);
        } catch (IllegalArgumentException e) {
            reject(redirectAttributes, e, "failedGridForm", form);
        }
        return backToActs(redirectAttributes, id);
    }

    @PostMapping("/act-types/{id}/grids/{gridId}/delete")
    public String deleteGrid(@PathVariable Long id, @PathVariable Long gridId, RedirectAttributes redirectAttributes) {
        feeConfigurationService.deleteGrid(id, gridId);
        adminActivityLogger.log("Șters grilă de onorarii");
        redirectAttributes.addFlashAttribute("success", "Grila a fost ștearsă.");
        return backToActs(redirectAttributes, id);
    }

    @PostMapping("/fixed-acts")
    public String saveFixedFeeActs(@ModelAttribute FixedFeeActsForm form, BindingResult bindingResult,
                                   RedirectAttributes redirectAttributes) {
        try {
            requireNoBindingErrors(bindingResult);
            feeConfigurationService.saveFixedFeeActs(form);
            adminActivityLogger.log("Actualizat actele cu onorariu fix");
            redirectAttributes.addFlashAttribute("success", "Actele cu onorariu fix au fost salvate.");
        } catch (IllegalArgumentException e) {
            reject(redirectAttributes, e, "fixedFeeActsForm", form);
        }
        return backTo(redirectAttributes, "fixed");
    }

    @PostMapping("/vat")
    public String saveVatRates(@ModelAttribute VatRatesForm form, BindingResult bindingResult,
                               RedirectAttributes redirectAttributes) {
        try {
            requireNoBindingErrors(bindingResult);
            feeConfigurationService.saveVatRates(form);
            adminActivityLogger.log("Actualizat cotele de TVA pentru onorarii");
            redirectAttributes.addFlashAttribute("success", "Cotele de TVA au fost salvate.");
        } catch (IllegalArgumentException e) {
            reject(redirectAttributes, e, "vatRatesForm", form);
        }
        return backTo(redirectAttributes, "vat");
    }

    @PostMapping("/tax")
    public String saveTaxSettings(@ModelAttribute FeeTaxSettingsForm form, BindingResult bindingResult,
                                  RedirectAttributes redirectAttributes) {
        try {
            requireNoBindingErrors(bindingResult);
            feeConfigurationService.saveTaxSettings(form);
            adminActivityLogger.log("Actualizat impozitul pe transfer și tariful OCPI");
            redirectAttributes.addFlashAttribute("success", "Valorile au fost salvate.");
        } catch (IllegalArgumentException e) {
            reject(redirectAttributes, e, "taxSettingsForm", form);
        }
        return backTo(redirectAttributes, "tax");
    }

    private static void requireNoBindingErrors(BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            throw new IllegalArgumentException(INVALID_NUMBERS);
        }
    }

    private static void reject(RedirectAttributes redirectAttributes, IllegalArgumentException e,
                               String formAttribute, Object form) {
        log.debug("Fee configuration rejected: {}", e.getMessage());
        redirectAttributes.addFlashAttribute("error", e.getMessage());
        redirectAttributes.addFlashAttribute(formAttribute, form);
    }

    private static String backToActs(RedirectAttributes redirectAttributes, Long actTypeId) {
        redirectAttributes.addAttribute("actTypeId", actTypeId);
        return backTo(redirectAttributes, "acts");
    }

    private static String backTo(RedirectAttributes redirectAttributes, String tab) {
        redirectAttributes.addAttribute("config", tab);
        return REDIRECT;
    }
}
