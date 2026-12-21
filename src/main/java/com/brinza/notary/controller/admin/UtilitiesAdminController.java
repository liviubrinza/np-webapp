package com.brinza.notary.controller.admin;

import com.brinza.notary.dto.FeeCalculationRequest;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Utilitare page: one tab per work tool (Curs valutar, Onorarii). The Onorarii calculator's values
 * are edited in Configurare &gt; Onorarii ({@link FeeConfigurationAdminController}).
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

    /** Onorarii calculator; computes once an act has been chosen. Its values are configured in Configurare &gt; Onorarii. */
    @GetMapping("/fees")
    public String showFees(@ModelAttribute("calc") FeeCalculationRequest calc, BindingResult bindingResult, Model model) {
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
        model.addAttribute("actTypes", feeConfigurationService.listActTypes());
        model.addAttribute("fixedFeeActs", notaryFeeService.listFixedFeeActs());
        return "admin/utilities/fees";
    }
}
