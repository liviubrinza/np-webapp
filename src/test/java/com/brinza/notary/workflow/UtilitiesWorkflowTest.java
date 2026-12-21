package com.brinza.notary.workflow;

import com.brinza.notary.domain.ActType;
import com.brinza.notary.repository.ActTypeRepository;
import com.brinza.notary.repository.VatRateRepository;
import com.brinza.notary.service.ExchangeRateService;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "notar", roles = "ADMIN")
class UtilitiesWorkflowTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ActTypeRepository actTypeRepository;
    @Autowired
    private VatRateRepository vatRateRepository;
    // Keeps the suite off the network; the BNR feed itself is covered by ExchangeRateServiceTest.
    @MockitoBean
    private ExchangeRateService exchangeRateService;

    private ActType seeded(String name) {
        return actTypeRepository.findByName(name).orElseThrow();
    }

    private MockHttpServletRequestBuilder saleOf(String price) {
        return get("/admin/utilities/fees")
                .param("act", "act-" + seeded("Vânzare").getId())
                .param("actDate", "2026-12-21")
                .param("declaredPrice", price)
                .param("shares[0].percent", "100")
                .param("shares[0].acquiredOn", "2010-05-01");
    }

    @Test
    void navbarLinksToUtilitiesForAdmins() throws Exception {
        when(exchangeRateService.fetchCurrentRates()).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/utilities/exchange-rates"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString(">Utilitare</a>")))
                .andExpect(content().string(Matchers.containsString("Curs valutar")))
                .andExpect(content().string(Matchers.containsString("Onorarii")));
    }

    @Test
    void seededConfigurationIsComplete() {
        assertThat(actTypeRepository.findAllByOrderByNameAsc()).extracting(ActType::getName)
                .contains("Vânzare", "Donație", "Donație cu uzufruct viager", "Ipotecă", "Partaj", "Antecontract");
        assertThat(vatRateRepository.count()).isEqualTo(2);
    }

    @Test
    void seededSaleIsBrokenDownPerBuyerAndSeller() throws Exception {
        mockMvc.perform(saleOf("250000"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("2,805.00 + 0.9% × (250,000.00 − 200,000.00) = 3,255.00 lei")))
                .andExpect(content().string(Matchers.containsString("45.00 lei")))      // archiving tariff
                .andExpect(content().string(Matchers.containsString("693.00 lei")))     // 21% x (3255 + 45)
                .andExpect(content().string(Matchers.containsString("375.00 lei")))
                .andExpect(content().string(Matchers.containsString("4,368.00 lei")))   // buyer total
                .andExpect(content().string(Matchers.containsString("2,500.00 lei")))   // 1% transfer tax
                .andExpect(content().string(Matchers.containsString("2,520.00 lei")));  // + extras CF
    }

    @Test
    void usufructDonationBetweenRelativesUsesTheEightyPercentBaseAndNoTax() throws Exception {
        mockMvc.perform(get("/admin/utilities/fees")
                        .param("act", "act-" + seeded("Donație cu uzufruct viager").getId())
                        .param("actDate", "2026-12-21")
                        .param("declaredPrice", "250000")
                        .param("kinshipExemption", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("Bază pentru onorariu (coeficient 80%)")))
                .andExpect(content().string(Matchers.containsString("= 2,805.00 lei")))
                .andExpect(content().string(Matchers.containsString("rude până la gradul al III-lea")));
    }

    @Test
    void archivingFeeIsEditableAndRejectsNegativeValues() throws Exception {
        ActType antecontract = seeded("Antecontract");
        assertThat(antecontract.getArchivingFee()).isEqualByComparingTo("0");

        mockMvc.perform(post("/admin/settings/fees/act-types/{id}", antecontract.getId()).with(csrf())
                        .param("name", "Antecontract").param("coefficientPercent", "100").param("coefficientOnFee", "true")
                        .param("legalReductionPercent", "0").param("archivingFee", "-1"))
                .andExpect(flash().attribute("error", Matchers.containsString("arhivare")));

        mockMvc.perform(post("/admin/settings/fees/act-types/{id}", antecontract.getId()).with(csrf())
                        .param("name", "Antecontract").param("coefficientPercent", "100").param("coefficientOnFee", "true")
                        .param("legalReductionPercent", "0").param("archivingFee", "30"))
                .andExpect(flash().attributeExists("success"));
        assertThat(seeded("Antecontract").getArchivingFee()).isEqualByComparingTo("30");
    }

    @Test
    void gridWithAGapIsRejectedAndPopupReopens() throws Exception {
        ActType sale = seeded("Vânzare");
        Long gridId = sale.getGrids().getFirst().getId();

        mockMvc.perform(post("/admin/settings/fees/act-types/{id}/grids/{gridId}", sale.getId(), gridId).with(csrf())
                        .param("effectiveFrom", "2024-01-26").param("minimumFee", "230")
                        .param("brackets[0].lowerBound", "0").param("brackets[0].upperBound", "20000")
                        .param("brackets[0].fixedAmount", "0").param("brackets[0].percentage", "2.2")
                        .param("brackets[1].lowerBound", "20001")
                        .param("brackets[1].fixedAmount", "440").param("brackets[1].percentage", "1.9"))
                .andExpect(redirectedUrl("/admin/settings/fees?actTypeId=" + sale.getId() + "&tab=acts"))
                .andExpect(flash().attribute("error", Matchers.containsString("nu este continuă")));
    }

    @Test
    void savedGridIsUsedByTheCalculatorAndWarnsAboutMismatchedFixedAmounts() throws Exception {
        ActType sale = seeded("Vânzare");
        Long gridId = sale.getGrids().getFirst().getId();

        mockMvc.perform(post("/admin/settings/fees/act-types/{id}/grids/{gridId}", sale.getId(), gridId).with(csrf())
                        .param("effectiveFrom", "2024-01-26").param("minimumFee", "100")
                        .param("brackets[0].lowerBound", "0").param("brackets[0].upperBound", "1000")
                        .param("brackets[0].fixedAmount", "0").param("brackets[0].percentage", "1")
                        // index gap = a row removed in the browser
                        .param("brackets[2].lowerBound", "1000")
                        .param("brackets[2].fixedAmount", "50").param("brackets[2].percentage", "2"))
                .andExpect(flash().attribute("warnings", Matchers.hasSize(1)));

        // 50 + 2% x (300000 - 1000) = 6030
        mockMvc.perform(saleOf("300000"))
                .andExpect(content().string(Matchers.containsString("= 6,030.00 lei")));
    }

    @Test
    void gridSavedWithThousandsSeparatorsIsStoredAsPlainNumbers() throws Exception {
        ActType sale = seeded("Vânzare");
        Long gridId = sale.getGrids().getFirst().getId();

        mockMvc.perform(post("/admin/settings/fees/act-types/{id}/grids/{gridId}", sale.getId(), gridId).with(csrf())
                        .param("effectiveFrom", "2024-01-26").param("minimumFee", "1,000")
                        .param("brackets[0].lowerBound", "0").param("brackets[0].upperBound", "100,000")
                        .param("brackets[0].fixedAmount", "0").param("brackets[0].percentage", "1")
                        .param("brackets[1].lowerBound", "100,000")
                        .param("brackets[1].fixedAmount", "1,000").param("brackets[1].percentage", "0.5"))
                .andExpect(flash().attributeExists("success"));

        // 1,000 + 0.5% x (300,000 - 100,000) = 2,000 (shown in the calculator's Romanian format)
        mockMvc.perform(saleOf("300000"))
                .andExpect(content().string(Matchers.containsString("= 2,000.00 lei")));
    }

    @Test
    void editedVatHistoryAppliesByActDate() throws Exception {
        mockMvc.perform(post("/admin/settings/fees/vat").with(csrf())
                        .param("rates[0].effectiveFrom", "2017-01-01").param("rates[0].ratePercent", "19")
                        .param("rates[1].effectiveFrom", "2026-12-01").param("rates[1].ratePercent", "25"))
                .andExpect(redirectedUrl("/admin/settings/fees?tab=vat"));

        mockMvc.perform(saleOf("250000"))
                .andExpect(content().string(Matchers.containsString("TVA (25%)")))
                .andExpect(content().string(Matchers.containsString("825.00 lei"))); // 25% x (3255 + 45)
    }

    @Test
    void fixedFeeActOnlyShowsTheClientSide() throws Exception {
        String procura = "fixed-" + mockMvc.perform(get("/admin/utilities/fees")).andReturn().getResponse()
                .getContentAsString().replaceAll("(?s).*value=\"fixed-(\\d+)\"[^>]*>Procură<.*", "$1");

        mockMvc.perform(get("/admin/utilities/fees").param("act", procura).param("actDate", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("Onorariu fix")))
                .andExpect(content().string(Matchers.containsString("121.00 lei")))   // 100 + 21% VAT
                .andExpect(content().string(Matchers.not(Matchers.containsString("id=\"sellerBreakdown\""))));
    }

    @Test
    @WithAnonymousUser
    void anonymousIsRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/admin/utilities/fees"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
    }
}
