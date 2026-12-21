package com.brinza.notary.controller.admin;

import com.brinza.notary.domain.FeePayer;
import com.brinza.notary.dto.FeeCalculationRequest;
import com.brinza.notary.dto.FeeGridForm;
import com.brinza.notary.service.ExchangeRateService;
import com.brinza.notary.service.FeeConfigurationService;
import com.brinza.notary.service.NotaryFeeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Utilitare page: one tab per work tool (Curs valutar, Onorarii). The Onorarii tab's
 * "Configurare valori" pop-up is rendered here too; its saves go to
 * {@link FeeConfigurationAdminController}, which redirects back with {@code config=<tab>} so the
 * pop-up reopens where the user was.
 */
@Controller
@RequestMapping("/admin/utilities")
public class UtilitiesAdminController {

    private static final Logger log = LoggerFactory.getLogger(UtilitiesAdminController.class);

    private final ExchangeRateService exchangeRateService;
    private final NotaryFeeService notaryFeeService;
    private final FeeConfigurationService feeConfigurationService;

    public UtilitiesAdminController(ExchangeRateService exchangeRateService, NotaryFeeService notaryFeeService,
                                    FeeConfigurationService feeConfigurationService) {
        this.exchangeRateService = exchangeRateService;
        this.notaryFeeService = notaryFeeService;
        this.feeConfigurationService = feeConfigurationService;
    }

    @GetMapping
    public String index() {
        return "redirect:/admin/utilities/exchange-rates";
    }

    @GetMapping("/exchange-rates")
    public String showExchangeRates(Model model) {
        model.addAttribute("exchangeRates", exchangeRateService.fetchCurrentRates().orElse(null));
        return "admin/utilities/exchange-rates";
    }

    @PostMapping("/exchange-rates/refresh")
    public String refreshExchangeRates(RedirectAttributes redirectAttributes) {
        if (exchangeRateService.refreshRates()) {
            redirectAttributes.addFlashAttribute("success", "Cursul a fost reîncărcat de la BNR.");
        } else {
            redirectAttributes.addFlashAttribute("error",
                    "Cursul BNR nu a putut fi reîncărcat. Încercați din nou mai târziu.");
        }
        return "redirect:/admin/utilities/exchange-rates";
    }

    /**
     * Calculator (computes once an act has been chosen) plus the configuration pop-up's content.
     *
     * @param config     pop-up tab to open on load ({@code acts}, {@code fixed}, {@code vat}, {@code tax}); none keeps it closed
     * @param actTypeId  act type shown in the pop-up's "Tipuri de acte" tab; defaults to the first
     */
    @GetMapping("/fees")
    public String showFees(@ModelAttribute("calc") FeeCalculationRequest calc, BindingResult bindingResult,
                           @RequestParam(required = false) String config,
                           @RequestParam(required = false) Long actTypeId,
                           Model model) {
        if (calc.getActDate() == null) {
            calc.setActDate(LocalDate.now());
        }
        if (calc.getAct() != null && !calc.getAct().isBlank()) {
            if (bindingResult.hasErrors()) {
                model.addAttribute("calculationError", "Toate valorile trebuie să fie numere sau date valide.");
            } else {
                try {
                    model.addAttribute("result", notaryFeeService.calculate(calc));
                } catch (IllegalArgumentException e) {
                    log.debug("Fee calculation rejected: {}", e.getMessage());
                    model.addAttribute("calculationError", e.getMessage());
                }
            }
        }
        if (calc.getShares().stream().allMatch(share -> share == null || share.isBlank())) {
            calc.setShares(List.of(new FeeCalculationRequest.ShareRow(BigDecimal.valueOf(100), null)));
        }
        var actTypes = feeConfigurationService.listActTypes();
        model.addAttribute("actTypes", actTypes);
        model.addAttribute("fixedFeeActs", notaryFeeService.listFixedFeeActs());
        addConfiguration(model, config, actTypeId == null && !actTypes.isEmpty() ? actTypes.getFirst().getId() : actTypeId);
        return "admin/utilities/fees";
    }

    private void addConfiguration(Model model, String config, Long actTypeId) {
        model.addAttribute("configTab", config);
        model.addAttribute("feePayers", FeePayer.values());
        model.addAttribute("selectedActTypeId", actTypeId);
        // A rejected save comes back as a flash attribute, so the user's edits aren't lost.
        if (actTypeId != null) {
            if (!model.containsAttribute("actTypeForm")) {
                model.addAttribute("actTypeForm", feeConfigurationService.getActTypeForm(actTypeId));
            }
            List<FeeGridForm> grids = feeConfigurationService.getGridForms(actTypeId);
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
    }
}
