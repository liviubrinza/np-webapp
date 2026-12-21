package com.brinza.notary.controller.admin;

import com.brinza.notary.config.AdminSessionRegistry;
import com.brinza.notary.dto.ExchangeRateView;
import com.brinza.notary.dto.ExchangeRates;
import com.brinza.notary.dto.ActTypeForm;
import com.brinza.notary.dto.FeeCalculationResult;
import com.brinza.notary.dto.FeeGridForm;
import com.brinza.notary.dto.FeeTaxSettingsForm;
import com.brinza.notary.dto.FixedFeeActsForm;
import com.brinza.notary.dto.VatRatesForm;
import com.brinza.notary.service.AdminActivityLogger;
import com.brinza.notary.service.ExchangeRateService;
import com.brinza.notary.service.FeeConfigurationService;
import com.brinza.notary.service.GeoLocationService;
import com.brinza.notary.service.NotaryFeeService;
import com.brinza.notary.service.TrafficStatsService;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest({UtilitiesAdminController.class, FeeConfigurationAdminController.class})
@Import({AdminSessionRegistry.class, TrafficStatsService.class, GeoLocationService.class})
@WithMockUser(roles = "ADMIN")
class UtilitiesAdminControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private ExchangeRateService exchangeRateService;
    @MockitoBean
    private NotaryFeeService notaryFeeService;
    @MockitoBean
    private FeeConfigurationService feeConfigurationService;
    @MockitoBean
    private AdminActivityLogger adminActivityLogger;

    @BeforeEach
    void setUp() {
        ActTypeForm actTypeForm = new ActTypeForm();
        actTypeForm.setName("Vânzare");
        when(feeConfigurationService.getActTypeForm(any())).thenReturn(actTypeForm);
        when(feeConfigurationService.getFixedFeeActs()).thenReturn(new FixedFeeActsForm());
        when(feeConfigurationService.getVatRates()).thenReturn(new VatRatesForm());
        when(feeConfigurationService.getTaxSettings()).thenReturn(new FeeTaxSettingsForm());
    }

    @Test
    void indexRedirectsToFirstTab() throws Exception {
        mockMvc.perform(get("/admin/utilities"))
                .andExpect(redirectedUrl("/admin/utilities/exchange-rates"));
    }

    @Test
    void exchangeRatesTabShowsEurUsdAndHufPer100() throws Exception {
        when(exchangeRateService.fetchCurrentRates()).thenReturn(Optional.of(new ExchangeRates(LocalDate.of(2026, 12, 18), List.of(
                new ExchangeRateView("EUR", 1, new BigDecimal("5.3491")),
                new ExchangeRateView("USD", 1, new BigDecimal("4.9910")),
                new ExchangeRateView("HUF", 100, new BigDecimal("1.4616"))))));

        mockMvc.perform(get("/admin/utilities/exchange-rates"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/utilities/exchange-rates"))
                .andExpect(content().string(Matchers.containsString("18.12.2026")))
                .andExpect(content().string(Matchers.containsString("1 EUR")))
                .andExpect(content().string(Matchers.containsString("5,3491")))
                .andExpect(content().string(Matchers.containsString("100 HUF")))
                .andExpect(content().string(Matchers.containsString("1,4616")))
                // the in-page converter reads each row's raw rate and multiplier
                .andExpect(content().string(Matchers.containsString("data-rate=\"1.4616\" data-multiplier=\"100\"")))
                .andExpect(content().string(Matchers.containsString("Sumă în RON")))
                // "12,345,678.123": 8 integer digits + 2 thousands commas + '.' + 3 fractional digits
                .andExpect(content().string(Matchers.containsString("maxlength=\"14\"")));
    }

    @Test
    void exchangeRatesTabShowsWarningWhenBnrIsUnavailable() throws Exception {
        when(exchangeRateService.fetchCurrentRates()).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/utilities/exchange-rates"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("nu a putut fi încărcat")));
    }

    @Test
    void refreshReloadsRatesAndConfirms() throws Exception {
        when(exchangeRateService.refreshRates()).thenReturn(true);

        mockMvc.perform(post("/admin/utilities/exchange-rates/refresh").with(csrf()))
                .andExpect(redirectedUrl("/admin/utilities/exchange-rates"))
                .andExpect(flash().attributeExists("success"));
    }

    @Test
    void failedRefreshShowsError() throws Exception {
        when(exchangeRateService.refreshRates()).thenReturn(false);

        mockMvc.perform(post("/admin/utilities/exchange-rates/refresh").with(csrf()))
                .andExpect(redirectedUrl("/admin/utilities/exchange-rates"))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    void exchangeRatesTabHasRefreshButton() throws Exception {
        when(exchangeRateService.fetchCurrentRates()).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/utilities/exchange-rates"))
                .andExpect(content().string(Matchers.containsString("action=\"/admin/utilities/exchange-rates/refresh\"")))
                .andExpect(content().string(Matchers.containsString(
                        "<button type=\"submit\" class=\"btn btn-primary btn-sm\">Actualizează</button>")));
    }

    @Test
    void feesTabWithoutActShowsNoCalculationAndKeepsPopupClosed() throws Exception {
        mockMvc.perform(get("/admin/utilities/fees"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/utilities/fees"))
                .andExpect(model().attributeDoesNotExist("result"))
                .andExpect(content().string(Matchers.containsString("Configurare valori")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("data-open-tab"))));
    }

    @Test
    void feesTabShowsBreakdownWithBaseBracketAndFormula() throws Exception {
        when(notaryFeeService.calculate(any())).thenReturn(new FeeCalculationResult("Vânzare", false, LocalDate.of(2026, 12, 21),
                new BigDecimal("250000.00"), null, new BigDecimal("250000.00"), new BigDecimal("100"), new BigDecimal("250000.00"),
                LocalDate.of(2024, 1, 26),
                new FeeCalculationResult.AppliedBracket(new BigDecimal("200000"), new BigDecimal("600000"), new BigDecimal("2805"), new BigDecimal("0.9")),
                new BigDecimal("3255.00"), new BigDecimal("230.00"), false, new BigDecimal("3255.00"),
                BigDecimal.ZERO, new BigDecimal("0.00"), BigDecimal.ZERO, new BigDecimal("0.00"),
                new BigDecimal("3255.00"), new BigDecimal("45.00"), new BigDecimal("21"), new BigDecimal("693.00"),
                new BigDecimal("250000.00"), new BigDecimal("0.15"), new BigDecimal("375.00"), List.of(), new BigDecimal("4368.00"),
                new BigDecimal("250000.00"), null,
                List.of(new FeeCalculationResult.TaxLine(new BigDecimal("100"), LocalDate.of(2010, 1, 1), true,
                        new BigDecimal("250000.00"), BigDecimal.ONE, new BigDecimal("2500.00"))),
                new BigDecimal("2500.00"),
                List.of(new FeeCalculationResult.FeeLine("Extras CF pentru autentificare", new BigDecimal("20.00"))),
                new BigDecimal("2520.00")));

        mockMvc.perform(get("/admin/utilities/fees").param("act", "act-1").param("declaredPrice", "250000")
                        .param("actDate", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("200.000,00 – 600.000,00 lei")))
                .andExpect(content().string(Matchers.containsString(
                        "2.805,00 + 0,9% × (250.000,00 − 200.000,00) = 3.255,00 lei")))
                .andExpect(content().string(Matchers.containsString("Tarif administrare și arhivare")))
                .andExpect(content().string(Matchers.containsString("TVA (21%)")))
                .andExpect(content().string(Matchers.containsString("Intabulare OCPI (0,15% din 250.000,00)")))
                .andExpect(content().string(Matchers.containsString("4.368,00 lei")))
                .andExpect(content().string(Matchers.containsString("Extras CF pentru autentificare")))
                .andExpect(content().string(Matchers.containsString("2.520,00 lei")));
    }

    @Test
    void feesTabShowsCalculationError() throws Exception {
        when(notaryFeeService.calculate(any())).thenThrow(new IllegalArgumentException("Prețul declarat trebuie să fie mai mare decât 0."));

        mockMvc.perform(get("/admin/utilities/fees").param("act", "act-1"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("calculationError", "Prețul declarat trebuie să fie mai mare decât 0."));
    }

    @Test
    void configParamReopensPopupOnThatTab() throws Exception {
        mockMvc.perform(get("/admin/utilities/fees").param("config", "vat"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("data-open-tab=\"vat\"")));
    }

    @Test
    void savingAGridReopensPopupAndPassesOnWarnings() throws Exception {
        when(feeConfigurationService.updateGrid(eq(3L), eq(9L), any(FeeGridForm.class))).thenReturn(List.of("Tranșa de la 100.000,00 lei: ..."));

        mockMvc.perform(post("/admin/utilities/fees/config/act-types/3/grids/9").with(csrf())
                        .param("effectiveFrom", "2024-01-26").param("minimumFee", "230")
                        .param("brackets[0].lowerBound", "0").param("brackets[0].fixedAmount", "0")
                        .param("brackets[0].percentage", "2.2"))
                .andExpect(redirectedUrl("/admin/utilities/fees?actTypeId=3&config=acts"))
                .andExpect(flash().attributeExists("success"))
                .andExpect(flash().attribute("warnings", List.of("Tranșa de la 100.000,00 lei: ...")));

        verify(adminActivityLogger).log("Actualizat grilă de onorarii");
    }

    @Test
    void rejectedGridKeepsTheSubmittedForm() throws Exception {
        when(feeConfigurationService.updateGrid(eq(3L), eq(9L), any(FeeGridForm.class)))
                .thenThrow(new IllegalArgumentException("Grila nu este continuă"));

        mockMvc.perform(post("/admin/utilities/fees/config/act-types/3/grids/9").with(csrf())
                        .param("brackets[0].lowerBound", "5"))
                .andExpect(redirectedUrl("/admin/utilities/fees?actTypeId=3&config=acts"))
                .andExpect(flash().attribute("error", "Grila nu este continuă"))
                .andExpect(flash().attributeExists("failedGridForm"));
    }

    @Test
    void nonNumericConfigValueIsRejectedWithoutCallingService() throws Exception {
        mockMvc.perform(post("/admin/utilities/fees/config/tax").with(csrf()).param("transferTaxShortPercent", "abc"))
                .andExpect(redirectedUrl("/admin/utilities/fees?config=tax"))
                .andExpect(flash().attributeExists("error"));

        verify(feeConfigurationService, never()).saveTaxSettings(any());
    }

    @Test
    void creatingAnActTypeOpensItInThePopup() throws Exception {
        when(feeConfigurationService.createActType("Partaj voluntar")).thenReturn(12L);

        mockMvc.perform(post("/admin/utilities/fees/config/act-types").with(csrf()).param("name", "Partaj voluntar"))
                .andExpect(redirectedUrl("/admin/utilities/fees?actTypeId=12&config=acts"));
    }
}
