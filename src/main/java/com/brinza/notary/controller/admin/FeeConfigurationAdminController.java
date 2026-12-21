package com.brinza.notary.controller.admin;

import com.brinza.notary.domain.ActType;
import com.brinza.notary.domain.FeePayer;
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
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Configurare &gt; Onorarii: everything the Utilitare &gt; Onorarii calculator uses, in four sub-tabs
 * (act types with their grids and extra fees, fixed-fee acts, VAT, transfer tax and OCPI). Open to
 * ADMIN and TECHNICIAN. Every save redirects back with {@code tab=<sub-tab>} (and the act type being
 * edited) so the page shows where the user was; a rejected form is flashed back so the edits
 * aren't lost.
 */
@Controller
@RequestMapping("/admin/settings/fees")
public class FeeConfigurationAdminController {

    private static final Logger log = LoggerFactory.getLogger(FeeConfigurationAdminController.class);
    private static final String REDIRECT = "redirect:/admin/settings/fees";
    private static final String INVALID_NUMBERS = "Toate valorile trebuie să fie numere sau date valide.";

    private final FeeConfigurationService feeConfigurationService;
    private final AdminActivityLogger adminActivityLogger;

    public FeeConfigurationAdminController(FeeConfigurationService feeConfigurationService,
                                           AdminActivityLogger adminActivityLogger) {
        this.feeConfigurationService = feeConfigurationService;
        this.adminActivityLogger = adminActivityLogger;
    }

    /**
     * @param tab       sub-tab to show ({@code acts}, {@code fixed}, {@code vat}, {@code tax}); defaults to {@code acts}
     * @param actTypeId act type shown in "Tipuri de acte"; defaults to the first
     */
    @GetMapping
    public String show(@RequestParam(required = false) String tab, @RequestParam(required = false) Long actTypeId,
                       Model model) {
        List<ActType> actTypes = feeConfigurationService.listActTypes();
        Long selectedActTypeId = actTypeId == null && !actTypes.isEmpty() ? actTypes.getFirst().getId() : actTypeId;
        model.addAttribute("tab", tab);
        model.addAttribute("actTypes", actTypes);
        model.addAttribute("selectedActTypeId", selectedActTypeId);
        model.addAttribute("feePayers", FeePayer.values());
        if (selectedActTypeId != null) {
            if (!model.containsAttribute("actTypeForm")) {
                model.addAttribute("actTypeForm", feeConfigurationService.getActTypeForm(selectedActTypeId));
            }
            List<FeeGridForm> grids = feeConfigurationService.getGridForms(selectedActTypeId);
            FeeGridForm failedGrid = (FeeGridForm) model.getAttribute("failedGridForm");
            if (failedGrid != null) {
                grids = grids.stream()
                        .map(grid -> Objects.equals(grid.getId(), failedGrid.getId()) ? failedGrid : grid)
                        .toList();
            }
            model.addAttribute("gridForms", grids);
        }
        if (!model.containsAttribute("fixedFeeActsForm")) {
            model.addAttribute("fixedFeeActsForm", feeConfigurationService.getFixedFeeActs());
        }
        if (!model.containsAttribute("vatRatesForm")) {
            model.addAttribute("vatRatesForm", feeConfigurationService.getVatRates());
        }
        if (!model.containsAttribute("taxSettingsForm")) {
            model.addAttribute("taxSettingsForm", feeConfigurationService.getTaxSettings());
        }
        return "admin/settings/fees";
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
        redirectAttributes.addAttribute("tab", tab);
        return REDIRECT;
    }
}
