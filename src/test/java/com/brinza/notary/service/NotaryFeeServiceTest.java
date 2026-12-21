package com.brinza.notary.service;

import com.brinza.notary.domain.ActType;
import com.brinza.notary.domain.ActTypeExtraFee;
import com.brinza.notary.domain.FeeGrid;
import com.brinza.notary.domain.FeeGridBracket;
import com.brinza.notary.domain.FeePayer;
import com.brinza.notary.domain.FixedFeeAct;
import com.brinza.notary.domain.VatRate;
import com.brinza.notary.dto.FeeCalculationRequest;
import com.brinza.notary.dto.FeeCalculationRequest.ShareRow;
import com.brinza.notary.dto.FeeCalculationResult;
import com.brinza.notary.repository.ActTypeRepository;
import com.brinza.notary.repository.FixedFeeActRepository;
import com.brinza.notary.repository.VatRateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NotaryFeeServiceTest {

    private static final LocalDate ACT_DATE = LocalDate.of(2026, 12, 21);

    private ActTypeRepository actTypeRepository;
    private FixedFeeActRepository fixedFeeActRepository;
    private NotaryFeeService service;
    private ActType sale;

    @BeforeEach
    void setUp() {
        actTypeRepository = mock(ActTypeRepository.class);
        fixedFeeActRepository = mock(FixedFeeActRepository.class);
        VatRateRepository vatRateRepository = mock(VatRateRepository.class);
        FeeConfigurationService configuration = mock(FeeConfigurationService.class);
        service = new NotaryFeeService(actTypeRepository, fixedFeeActRepository, vatRateRepository, configuration);

        when(vatRateRepository.findAllByOrderByEffectiveFromAsc()).thenReturn(List.of(
                new VatRate(LocalDate.of(2017, 1, 1), new BigDecimal("19")),
                new VatRate(LocalDate.of(2025, 8, 1), new BigDecimal("21"))));
        when(configuration.decimalSetting(FeeConfigurationService.KEY_TRANSFER_TAX_SHORT_PERCENT)).thenReturn(new BigDecimal("3"));
        when(configuration.decimalSetting(FeeConfigurationService.KEY_TRANSFER_TAX_LONG_PERCENT)).thenReturn(new BigDecimal("1"));
        when(configuration.setting(FeeConfigurationService.KEY_HOLDING_YEARS_THRESHOLD)).thenReturn("3");
        when(configuration.decimalSetting(FeeConfigurationService.KEY_OCPI_INDIVIDUAL_PERCENT)).thenReturn(new BigDecimal("0.15"));
        when(configuration.decimalSetting(FeeConfigurationService.KEY_OCPI_LEGAL_ENTITY_PERCENT)).thenReturn(new BigDecimal("0.5"));

        sale = actType("Vânzare");
        sale.setTransferTaxApplicable(true);
        sale.setOcpiApplicable(true);
        sale.replaceExtraFees(List.of(new ActTypeExtraFee("Extras CF", new BigDecimal("20"), FeePayer.SELLER)));
        sale.addGrid(saleGrid(LocalDate.of(2024, 1, 26)));
        register(1L, sale);
    }

    /** OMJ 177/C/2024 sale grid, including its 1.730 vs 1.705 discontinuity at 100.000. */
    private static FeeGrid saleGrid(LocalDate effectiveFrom) {
        FeeGrid grid = new FeeGrid(effectiveFrom, new BigDecimal("230"));
        grid.replaceBrackets(List.of(
                bracket("0", "20000", "0", "2.2"),
                bracket("20000", "35000", "440", "1.9"),
                bracket("35000", "65000", "725", "1.6"),
                bracket("65000", "100000", "1205", "1.5"),
                bracket("100000", "200000", "1705", "1.1"),
                bracket("200000", "600000", "2805", "0.9"),
                bracket("600000", null, "6405", "0.6")));
        return grid;
    }

    private static FeeGridBracket bracket(String lower, String upper, String fixed, String percent) {
        return new FeeGridBracket(new BigDecimal(lower), upper == null ? null : new BigDecimal(upper),
                new BigDecimal(fixed), new BigDecimal(percent));
    }

    private static ActType actType(String name) {
        return new ActType(name);
    }

    private void register(Long id, ActType actType) {
        when(actTypeRepository.findById(id)).thenReturn(Optional.of(actType));
    }

    private static FeeCalculationRequest request(String act, String price) {
        FeeCalculationRequest request = new FeeCalculationRequest();
        request.setAct(act);
        request.setActDate(ACT_DATE);
        request.setDeclaredPrice(new BigDecimal(price));
        request.setShares(new ArrayList<>(List.of(new ShareRow(new BigDecimal("100"), LocalDate.of(2010, 1, 1)))));
        return request;
    }

    // ---- req 6/7/22: every bracket boundary, and the minimum fee ----

    @ParameterizedTest(name = "base {0} -> bracket from {1}, fee {2}")
    @CsvSource({
            "0.01,      0,      230.00",   // 2.2% x 0.01 -> minimum
            "10000,     0,      230.00",   // 220.00 -> minimum
            "10454.55,  0,      230.00",   // 230.0001 -> 230.00, just above the minimum
            "10500,     0,      231.00",
            "20000,     0,      440.00",   // upper bound is inclusive
            "20000.01,  20000,  440.00",
            "35000,     20000,  725.00",
            "35000.01,  35000,  725.00",
            "65000,     35000,  1205.00",
            "65000.01,  65000,  1205.00",
            "100000,    65000,  1730.00",  // end of 1.5% bracket
            "100000.01, 100000, 1705.00",  // next bracket's published fixed amount (grid discontinuity)
            "200000,    100000, 2805.00",
            "200000.01, 200000, 2805.00",
            "600000,    200000, 6405.00",
            "600000.01, 600000, 6405.00",
            "1000000,   600000, 8805.00"   // open-ended last bracket
    })
    void feeAtEveryBracketBoundary(String base, String expectedLowerBound, String expectedFee) {
        FeeCalculationResult result = service.calculate(request("act-1", base));

        assertThat(result.bracket().lowerBound()).isEqualByComparingTo(expectedLowerBound);
        assertThat(result.gridFee()).isEqualByComparingTo(expectedFee);
    }

    @Test
    void minimumIsFlaggedWhenApplied() {
        FeeCalculationResult result = service.calculate(request("act-1", "10000"));

        assertThat(result.formulaFee()).isEqualByComparingTo("220.00");
        assertThat(result.minimumApplied()).isTrue();
        assertThat(result.gridFee()).isEqualByComparingTo("230.00");
    }

    // ---- req 4/19/20: base, breakdown, totals ----

    @Test
    void fullSaleBreakdown() {
        FeeCalculationRequest request = request("act-1", "250000");

        FeeCalculationResult result = service.calculate(request);

        assertThat(result.baseValue()).isEqualByComparingTo("250000.00");
        assertThat(result.netFee()).isEqualByComparingTo("3255.00");      // 2805 + 0.9% x 50000
        assertThat(result.vatPercent()).isEqualByComparingTo("21");
        assertThat(result.vat()).isEqualByComparingTo("683.55");
        assertThat(result.ocpi()).isEqualByComparingTo("375.00");         // 0.15% x 250000
        assertThat(result.buyerTotal()).isEqualByComparingTo("4313.55");
        assertThat(result.transferTax()).isEqualByComparingTo("2500.00"); // 1%, held since 2010
        assertThat(result.sellerExtraFees()).extracting(FeeCalculationResult.FeeLine::amount)
                .usingElementComparator(BigDecimal::compareTo).containsExactly(new BigDecimal("20"));
        assertThat(result.sellerTotal()).isEqualByComparingTo("2520.00");
    }

    @Test
    void baseIsTheHigherOfPriceAndExpertise() {
        FeeCalculationRequest request = request("act-1", "200000");
        request.setExpertiseValue(new BigDecimal("250000"));

        FeeCalculationResult result = service.calculate(request);

        assertThat(result.baseValue()).isEqualByComparingTo("250000.00");
        assertThat(result.netFee()).isEqualByComparingTo("3255.00");
        assertThat(result.transferTax()).isEqualByComparingTo("2500.00");
    }

    @Test
    void expertiseLowerThanPriceIsIgnored() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setExpertiseValue(new BigDecimal("100000"));

        assertThat(service.calculate(request).baseValue()).isEqualByComparingTo("250000.00");
    }

    // ---- req 5: coefficient and where it applies ----

    @Test
    void coefficientReducesOnlyTheBasesItIsTickedFor() {
        sale.setCoefficientPercent(new BigDecimal("80"));
        sale.setCoefficientOnFee(true);

        FeeCalculationResult feeOnly = service.calculate(request("act-1", "250000"));
        assertThat(feeOnly.feeBase()).isEqualByComparingTo("200000.00");
        assertThat(feeOnly.netFee()).isEqualByComparingTo("2805.00");
        assertThat(feeOnly.ocpiBase()).isEqualByComparingTo("250000.00");
        assertThat(feeOnly.taxBase()).isEqualByComparingTo("250000.00");

        sale.setCoefficientOnTax(true);
        sale.setCoefficientOnOcpi(true);
        FeeCalculationResult everywhere = service.calculate(request("act-1", "250000"));
        assertThat(everywhere.ocpi()).isEqualByComparingTo("300.00");
        assertThat(everywhere.transferTax()).isEqualByComparingTo("2000.00");
    }

    // ---- req 9/12: grid and VAT valid on the act date ----

    @Test
    void usesTheGridValidOnTheActDate() {
        FeeGrid newer = new FeeGrid(LocalDate.of(2026, 6, 1), new BigDecimal("500"));
        newer.replaceBrackets(List.of(bracket("0", null, "0", "1")));
        sale.addGrid(newer);

        FeeCalculationRequest before = request("act-1", "250000");
        before.setActDate(LocalDate.of(2026, 5, 31));
        assertThat(service.calculate(before).netFee()).isEqualByComparingTo("3255.00");

        FeeCalculationRequest onTheDay = request("act-1", "250000");
        onTheDay.setActDate(LocalDate.of(2026, 6, 1));
        FeeCalculationResult result = service.calculate(onTheDay);
        assertThat(result.gridEffectiveFrom()).isEqualTo(LocalDate.of(2026, 6, 1));
        assertThat(result.netFee()).isEqualByComparingTo("2500.00");
    }

    @Test
    void actBeforeEveryGridIsRejected() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setActDate(LocalDate.of(2024, 1, 25));
        request.getShares().getFirst().setAcquiredOn(LocalDate.of(2000, 1, 1));

        assertThatThrownBy(() -> service.calculate(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Nu există o grilă");
    }

    @Test
    void usesTheVatRateValidOnTheActDate() {
        FeeCalculationRequest july = request("act-1", "250000");
        july.setActDate(LocalDate.of(2025, 7, 31));
        assertThat(service.calculate(july).vatPercent()).isEqualByComparingTo("19");

        FeeCalculationRequest august = request("act-1", "250000");
        august.setActDate(LocalDate.of(2025, 8, 1));
        assertThat(service.calculate(august).vatPercent()).isEqualByComparingTo("21");
    }

    // ---- req 13: legal reduction and markup ----

    @Test
    void legalReductionAppliesOnlyWhenChecked() {
        sale.setLegalReductionPercent(new BigDecimal("10"));
        FeeCalculationRequest request = request("act-1", "250000");

        assertThat(service.calculate(request).netFee()).isEqualByComparingTo("3255.00");

        request.setApplyLegalReduction(true);
        FeeCalculationResult reduced = service.calculate(request);
        assertThat(reduced.legalReductionAmount()).isEqualByComparingTo("325.50");
        assertThat(reduced.netFee()).isEqualByComparingTo("2929.50");
    }

    @Test
    void markupIsAddedAndRoundedHalfUp() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setMarkupPercent(new BigDecimal("10"));

        FeeCalculationResult result = service.calculate(request);

        assertThat(result.markupAmount()).isEqualByComparingTo("325.50");
        assertThat(result.netFee()).isEqualByComparingTo("3580.50");
        assertThat(result.vat()).isEqualByComparingTo("751.91"); // 751.905 -> half-up
    }

    @Test
    void negativeMarkupCannotPushTheFeeBelowTheGrid() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setMarkupPercent(new BigDecimal("-5"));

        assertThatThrownBy(() -> service.calculate(request)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- archiving tariff ----

    @Test
    void archivingFeeIsAddedAfterAdjustmentsAndBearsVat() {
        sale.setArchivingFee(new BigDecimal("45"));
        sale.setLegalReductionPercent(new BigDecimal("10"));
        FeeCalculationRequest request = request("act-1", "250000");
        request.setApplyLegalReduction(true);
        request.setMarkupPercent(new BigDecimal("10"));

        FeeCalculationResult result = service.calculate(request);

        // 3255 - 10% = 2929.50; + 10% = 3222.45; VAT 21% on (3222.45 + 45) = 686.16 (686.1645)
        assertThat(result.netFee()).isEqualByComparingTo("3222.45");
        assertThat(result.archivingFee()).isEqualByComparingTo("45.00");
        assertThat(result.vat()).isEqualByComparingTo("686.16");
        assertThat(result.buyerTotal()).isEqualByComparingTo("4328.61"); // + 375 OCPI
    }

    @Test
    void archivingFeeMatchesNotariProForASale() {
        sale.setArchivingFee(new BigDecimal("45"));

        FeeCalculationResult result = service.calculate(request("act-1", "250000"));

        // notari.pro: (3255 + 45) x 1.21 = 3993
        assertThat(result.netFee().add(result.archivingFee()).add(result.vat())).isEqualByComparingTo("3993.00");
    }

    // ---- req 17: OCPI ----

    @Test
    void legalEntityBuyerPaysTheLegalEntityOcpiRate() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setBuyerLegalEntity(true);

        assertThat(service.calculate(request).ocpi()).isEqualByComparingTo("1250.00");
    }

    @Test
    void ocpiIsOmittedWhereItDoesNotApply() {
        sale.setOcpiApplicable(false);

        FeeCalculationResult result = service.calculate(request("act-1", "250000"));

        assertThat(result.ocpi()).isNull();
        assertThat(result.buyerTotal()).isEqualByComparingTo("3938.55");
    }

    // ---- req 14/15: transfer tax per share ----

    @Test
    void heldExactlyThreeYearsIsStillTheShortRate() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.getShares().getFirst().setAcquiredOn(ACT_DATE.minusYears(3));

        assertThat(service.calculate(request).transferTax()).isEqualByComparingTo("7500.00");
    }

    @Test
    void heldOneDayOverThreeYearsIsTheLongRate() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.getShares().getFirst().setAcquiredOn(ACT_DATE.minusYears(3).minusDays(1));

        assertThat(service.calculate(request).transferTax()).isEqualByComparingTo("2500.00");
    }

    @Test
    void sharesAcquiredAtDifferentDatesAreTaxedSeparately() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setShares(List.of(
                new ShareRow(new BigDecimal("50"), LocalDate.of(2010, 1, 1)),
                new ShareRow(new BigDecimal("50"), LocalDate.of(2025, 1, 1))));

        FeeCalculationResult result = service.calculate(request);

        assertThat(result.taxLines()).hasSize(2);
        assertThat(result.taxLines().get(0).amount()).isEqualByComparingTo("1250.00"); // 1% x 125000
        assertThat(result.taxLines().get(1).amount()).isEqualByComparingTo("3750.00"); // 3% x 125000
        assertThat(result.transferTax()).isEqualByComparingTo("5000.00");
    }

    @Test
    void sharesMustAddUpToOneHundredPercent() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setShares(List.of(new ShareRow(new BigDecimal("60"), LocalDate.of(2010, 1, 1))));

        assertThatThrownBy(() -> service.calculate(request)).hasMessageContaining("100%");
    }

    @Test
    void acquisitionDateIsRequiredWhenTaxIsDue() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setShares(List.of(new ShareRow(new BigDecimal("100"), null)));

        assertThatThrownBy(() -> service.calculate(request)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acquisitionAfterTheActIsRejected() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.getShares().getFirst().setAcquiredOn(ACT_DATE.plusDays(1));

        assertThatThrownBy(() -> service.calculate(request)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- req 16: exemptions ----

    @Test
    void noTaxWhenSellerIsALegalEntity() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setSellerLegalEntity(true);

        FeeCalculationResult result = service.calculate(request);

        assertThat(result.transferTax()).isEqualByComparingTo("0");
        assertThat(result.taxNote()).contains("persoană juridică");
        assertThat(result.sellerTotal()).isEqualByComparingTo("20.00");
    }

    @Test
    void kinshipExemptionOnlyWhereTheActTypeAllowsIt() {
        FeeCalculationRequest request = request("act-1", "250000");
        request.setKinshipExemption(true);
        assertThat(service.calculate(request).transferTax()).isEqualByComparingTo("2500.00");

        sale.setKinshipExemptionAllowed(true);
        FeeCalculationResult donation = service.calculate(request);
        assertThat(donation.transferTax()).isEqualByComparingTo("0");
        assertThat(donation.taxNote()).contains("rude");
    }

    @Test
    void noTaxForActTypesWithoutTransferTax() {
        sale.setTransferTaxApplicable(false);
        FeeCalculationRequest request = request("act-1", "250000");
        request.setShares(List.of());

        FeeCalculationResult result = service.calculate(request);

        assertThat(result.taxLines()).isEmpty();
        assertThat(result.taxNote()).isNotNull();
    }

    // ---- req 18: extra fees ----

    @Test
    void buyerExtraFeesAreAddedToTheBuyerTotal() {
        sale.replaceExtraFees(List.of(new ActTypeExtraFee("Taxă registru", new BigDecimal("15.50"), FeePayer.BUYER)));

        FeeCalculationResult result = service.calculate(request("act-1", "250000"));

        assertThat(result.buyerTotal()).isEqualByComparingTo("4329.05");
        assertThat(result.sellerExtraFees()).isEmpty();
    }

    // ---- req 11: fixed-fee acts ----

    @Test
    void fixedFeeActGetsVatAndOptionalMarkupOnly() {
        when(fixedFeeActRepository.findById(5L)).thenReturn(Optional.of(new FixedFeeAct("Procură", new BigDecimal("100"))));
        FeeCalculationRequest request = new FeeCalculationRequest();
        request.setAct("fixed-5");
        request.setActDate(ACT_DATE);
        request.setMarkupPercent(new BigDecimal("50"));

        FeeCalculationResult result = service.calculate(request);

        assertThat(result.fixedFee()).isTrue();
        assertThat(result.netFee()).isEqualByComparingTo("150.00");
        assertThat(result.vat()).isEqualByComparingTo("31.50");
        assertThat(result.buyerTotal()).isEqualByComparingTo("181.50");
    }

    @Test
    void missingActIsRejected() {
        FeeCalculationRequest request = request(null, "250000");

        assertThatThrownBy(() -> service.calculate(request)).hasMessageContaining("Alegeți tipul actului");
    }
}
