package com.brinza.notary.controller.admin;

import com.brinza.notary.config.AdminSessionRegistry;
import com.brinza.notary.dto.ActTypeForm;
import com.brinza.notary.dto.FeeGridForm;
import com.brinza.notary.dto.FeeTaxSettingsForm;
import com.brinza.notary.dto.FixedFeeActsForm;
import com.brinza.notary.dto.VatRatesForm;
import com.brinza.notary.service.AdminActivityLogger;
import com.brinza.notary.service.FeeConfigurationService;
import com.brinza.notary.service.GeoLocationService;
import com.brinza.notary.service.TrafficStatsService;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(FeeConfigurationAdminController.class)
@Import({AdminSessionRegistry.class, TrafficStatsService.class, GeoLocationService.class})
@WithMockUser(roles = "ADMIN")
class FeeConfigurationAdminControllerTest {

    @Autowired
    private MockMvc mockMvc;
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
    void rendersAsAConfigurarePageOnItsOwnTab() throws Exception {
        mockMvc.perform(get("/admin/settings/fees"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/settings/fees"))
                .andExpect(content().string(Matchers.containsString("<h1 class=\"h3 mb-4\">Configurare</h1>")))
                .andExpect(content().string(Matchers.matchesPattern(
                        "(?s).*class=\"nav-link active\"\\s+href=\"/admin/settings/fees\">Onorarii</a>.*")))
                .andExpect(content().string(Matchers.containsString("Tipuri de acte")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("modal"))));
    }

    @Test
    void numericInputsUseTheGroupedTextFormatter() throws Exception {
        mockMvc.perform(get("/admin/settings/fees"))
                .andExpect(content().string(Matchers.not(Matchers.containsString("type=\"number\""))))
                .andExpect(content().string(Matchers.containsString("js-number")))
                .andExpect(content().string(Matchers.matchesPattern("(?s).*/js/number-input-[0-9a-f]{32}\\.js.*")));
    }

    @Test
    void groupedNumbersBindWithoutTheirThousandsSeparators() throws Exception {
        mockMvc.perform(post("/admin/settings/fees/act-types/3/grids/9").with(csrf())
                        .param("effectiveFrom", "2024-01-26").param("minimumFee", "1,230.50")
                        .param("brackets[0].lowerBound", "0").param("brackets[0].upperBound", "20,000")
                        .param("brackets[0].fixedAmount", "0").param("brackets[0].percentage", "2.2")
                        .param("brackets[1].lowerBound", "20,000").param("brackets[1].fixedAmount", "1,234,567.89")
                        .param("brackets[1].percentage", "1.9"))
                .andExpect(flash().attributeExists("success"));

        ArgumentCaptor<FeeGridForm> form = ArgumentCaptor.forClass(FeeGridForm.class);
        verify(feeConfigurationService).updateGrid(eq(3L), eq(9L), form.capture());
        assertThat(form.getValue().getMinimumFee()).isEqualByComparingTo("1230.50");
        assertThat(form.getValue().getBrackets().get(0).getUpperBound()).isEqualByComparingTo("20000");
        assertThat(form.getValue().getBrackets().get(1).getFixedAmount()).isEqualByComparingTo("1234567.89");
    }

    @Test
    void groupedIntegerBindsToo() throws Exception {
        mockMvc.perform(post("/admin/settings/fees/tax").with(csrf())
                        .param("transferTaxShortPercent", "3").param("transferTaxLongPercent", "1")
                        .param("holdingYearsThreshold", "1,000")
                        .param("ocpiIndividualPercent", "0.15").param("ocpiLegalEntityPercent", "0.5"))
                .andExpect(flash().attributeExists("success"));

        ArgumentCaptor<FeeTaxSettingsForm> form = ArgumentCaptor.forClass(FeeTaxSettingsForm.class);
        verify(feeConfigurationService).saveTaxSettings(form.capture());
        assertThat(form.getValue().getHoldingYearsThreshold()).isEqualTo(1000);
    }

    @Test
    void tabParamSelectsThatSubTab() throws Exception {
        mockMvc.perform(get("/admin/settings/fees").param("tab", "vat"))
                .andExpect(content().string(Matchers.matchesPattern(
                        "(?s).*class=\"tab-pane fade show active\" id=\"cfg-vat\".*")));
    }

    @Test
    void savingAGridReturnsToItsActTypeWithWarnings() throws Exception {
        when(feeConfigurationService.updateGrid(eq(3L), eq(9L), any(FeeGridForm.class))).thenReturn(List.of("Tranșa de la 100.000,00 lei: ..."));

        mockMvc.perform(post("/admin/settings/fees/act-types/3/grids/9").with(csrf())
                        .param("effectiveFrom", "2024-01-26").param("minimumFee", "230")
                        .param("brackets[0].lowerBound", "0").param("brackets[0].fixedAmount", "0")
                        .param("brackets[0].percentage", "2.2"))
                .andExpect(redirectedUrl("/admin/settings/fees?actTypeId=3&tab=acts"))
                .andExpect(flash().attributeExists("success"))
                .andExpect(flash().attribute("warnings", List.of("Tranșa de la 100.000,00 lei: ...")));

        verify(adminActivityLogger).log("Actualizat grilă de onorarii");
    }

    @Test
    void rejectedGridKeepsTheSubmittedForm() throws Exception {
        when(feeConfigurationService.updateGrid(eq(3L), eq(9L), any(FeeGridForm.class)))
                .thenThrow(new IllegalArgumentException("Grila nu este continuă"));

        mockMvc.perform(post("/admin/settings/fees/act-types/3/grids/9").with(csrf())
                        .param("brackets[0].lowerBound", "5"))
                .andExpect(redirectedUrl("/admin/settings/fees?actTypeId=3&tab=acts"))
                .andExpect(flash().attribute("error", "Grila nu este continuă"))
                .andExpect(flash().attributeExists("failedGridForm"));
    }

    @Test
    void nonNumericValueIsRejectedWithoutCallingService() throws Exception {
        mockMvc.perform(post("/admin/settings/fees/tax").with(csrf()).param("transferTaxShortPercent", "abc"))
                .andExpect(redirectedUrl("/admin/settings/fees?tab=tax"))
                .andExpect(flash().attributeExists("error"));

        verify(feeConfigurationService, never()).saveTaxSettings(any());
    }

    @Test
    void creatingAnActTypeOpensIt() throws Exception {
        when(feeConfigurationService.createActType("Partaj voluntar")).thenReturn(12L);

        mockMvc.perform(post("/admin/settings/fees/act-types").with(csrf()).param("name", "Partaj voluntar"))
                .andExpect(redirectedUrl("/admin/settings/fees?actTypeId=12&tab=acts"));
    }
}
