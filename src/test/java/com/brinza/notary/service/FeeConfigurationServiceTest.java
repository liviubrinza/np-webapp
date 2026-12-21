package com.brinza.notary.service;

import com.brinza.notary.domain.ActType;
import com.brinza.notary.domain.FeeGrid;
import com.brinza.notary.domain.FeeGridBracket;
import com.brinza.notary.dto.FeeGridForm;
import com.brinza.notary.dto.FeeGridForm.BracketRow;
import com.brinza.notary.dto.FixedFeeActsForm;
import com.brinza.notary.dto.VatRatesForm;
import com.brinza.notary.repository.ActTypeRepository;
import com.brinza.notary.repository.FixedFeeActRepository;
import com.brinza.notary.repository.SystemSettingRepository;
import com.brinza.notary.repository.VatRateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FeeConfigurationServiceTest {

    private ActTypeRepository actTypeRepository;
    private FeeConfigurationService service;

    @BeforeEach
    void setUp() {
        actTypeRepository = mock(ActTypeRepository.class);
        service = new FeeConfigurationService(actTypeRepository, mock(FixedFeeActRepository.class),
                mock(VatRateRepository.class), mock(SystemSettingRepository.class));
    }

    private static BracketRow row(String lower, String upper, String fixed, String percent) {
        return new BracketRow(new BigDecimal(lower), upper == null ? null : new BigDecimal(upper),
                new BigDecimal(fixed), new BigDecimal(percent));
    }

    private static List<BracketRow> officialSaleGrid() {
        return List.of(
                row("0", "20000", "0", "2.2"),
                row("20000", "35000", "440", "1.9"),
                row("35000", "65000", "725", "1.6"),
                row("65000", "100000", "1205", "1.5"),
                row("100000", "200000", "1705", "1.1"),
                row("200000", "600000", "2805", "0.9"),
                row("600000", null, "6405", "0.6"));
    }

    // ---- req 10: continuity, overlaps, warnings ----

    @Test
    void officialGridIsValidButWarnsAboutItsOneDiscontinuity() {
        List<String> warnings = FeeConfigurationService.validateBrackets(officialSaleGrid());

        assertThat(warnings).singleElement().asString()
                .contains("100,000.00").contains("1,705.00").contains("1,730.00");
    }

    @Test
    void gapBetweenBracketsIsRejected() {
        assertThatThrownBy(() -> FeeConfigurationService.validateBrackets(List.of(
                row("0", "20000", "0", "2.2"),
                row("20001", null, "440", "1.9"))))
                .hasMessageContaining("nu este continuă");
    }

    @Test
    void overlappingBracketsAreRejected() {
        assertThatThrownBy(() -> FeeConfigurationService.validateBrackets(List.of(
                row("0", "20000", "0", "2.2"),
                row("19000", null, "440", "1.9"))))
                .hasMessageContaining("se suprapun");
    }

    @Test
    void firstBracketMustStartAtZero() {
        assertThatThrownBy(() -> FeeConfigurationService.validateBrackets(List.of(row("1", null, "0", "2.2"))))
                .hasMessageContaining("0 lei");
    }

    @Test
    void onlyTheLastBracketMayBeOpenEnded() {
        assertThatThrownBy(() -> FeeConfigurationService.validateBrackets(List.of(
                row("0", null, "0", "2.2"),
                row("20000", null, "440", "1.9"))))
                .hasMessageContaining("Doar ultima");
    }

    @Test
    void lastBracketMustBeOpenEnded() {
        assertThatThrownBy(() -> FeeConfigurationService.validateBrackets(List.of(row("0", "20000", "0", "2.2"))))
                .hasMessageContaining("Ultima tranșă");
    }

    @Test
    void upperBoundMustExceedLowerBound() {
        assertThatThrownBy(() -> FeeConfigurationService.validateBrackets(List.of(
                row("0", "0", "0", "2.2"),
                row("0", null, "0", "1"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void percentageAbove100IsRejected() {
        assertThatThrownBy(() -> FeeConfigurationService.validateBrackets(List.of(row("0", null, "0", "101"))))
                .hasMessageContaining("procent");
    }

    @Test
    void updateGridSortsRowsDropsBlanksAndReplacesBrackets() {
        ActType actType = new ActType("Vânzare");
        FeeGrid grid = new FeeGrid(LocalDate.of(2024, 1, 26), new BigDecimal("230"));
        grid.replaceBrackets(List.of(new FeeGridBracket(BigDecimal.ZERO, null, BigDecimal.ZERO, BigDecimal.ONE)));
        actType.addGrid(grid);
        when(actTypeRepository.findById(1L)).thenReturn(Optional.of(actType));
        FeeGridForm form = new FeeGridForm();
        form.setEffectiveFrom(LocalDate.of(2025, 1, 1));
        form.setMinimumFee(new BigDecimal("250"));
        form.setBrackets(new ArrayList<>(List.of(row("20000", null, "440", "1.9"), new BracketRow(), row("0", "20000", "0", "2.2"))));

        List<String> warnings = service.updateGrid(1L, null, form);

        assertThat(warnings).isEmpty();
        assertThat(grid.getEffectiveFrom()).isEqualTo(LocalDate.of(2025, 1, 1));
        assertThat(grid.getBrackets()).extracting(FeeGridBracket::getLowerBound)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(BigDecimal.ZERO, new BigDecimal("20000"));
    }

    @Test
    void twoGridsCannotStartOnTheSameDate() {
        ActType actType = new ActType("Vânzare");
        actType.addGrid(new FeeGrid(LocalDate.of(2024, 1, 26), BigDecimal.ZERO));
        when(actTypeRepository.findById(1L)).thenReturn(Optional.of(actType));

        assertThatThrownBy(() -> service.createGrid(1L, LocalDate.of(2024, 1, 26)))
                .hasMessageContaining("aceast");
    }

    @Test
    void newGridCopiesTheLatestOne() {
        ActType actType = new ActType("Vânzare");
        FeeGrid latest = new FeeGrid(LocalDate.of(2024, 1, 26), new BigDecimal("230"));
        latest.replaceBrackets(List.of(new FeeGridBracket(BigDecimal.ZERO, null, BigDecimal.ZERO, new BigDecimal("2.2"))));
        actType.addGrid(latest);
        when(actTypeRepository.findById(1L)).thenReturn(Optional.of(actType));

        service.createGrid(1L, LocalDate.of(2027, 1, 1));

        FeeGrid created = actType.getGrids().getLast();
        assertThat(created.getMinimumFee()).isEqualByComparingTo("230");
        assertThat(created.getBrackets()).singleElement()
                .extracting(FeeGridBracket::getPercentage).isEqualTo(new BigDecimal("2.2"));
    }

    @Test
    void messagesUseTheAppWideNumberFormat() {
        assertThat(FeeConfigurationService.formatLei(new BigDecimal("1234567.891"))).isEqualTo("1,234,567.89 lei");
        assertThat(FeeConfigurationService.formatLei(new BigDecimal("0.005"))).isEqualTo("0.01 lei");
    }

    // ---- other tables ----

    @Test
    void vatRatesNeedDistinctDates() {
        VatRatesForm form = new VatRatesForm();
        form.setRates(List.of(
                new VatRatesForm.Row(LocalDate.of(2025, 8, 1), new BigDecimal("21")),
                new VatRatesForm.Row(LocalDate.of(2025, 8, 1), new BigDecimal("19"))));

        assertThatThrownBy(() -> service.saveVatRates(form)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void atLeastOneVatRateIsRequired() {
        assertThatThrownBy(() -> service.saveVatRates(new VatRatesForm())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fixedFeeActNamesMustBeUnique() {
        FixedFeeActsForm form = new FixedFeeActsForm();
        form.setActs(List.of(
                new FixedFeeActsForm.Row("Procură", new BigDecimal("100")),
                new FixedFeeActsForm.Row("Procură ", new BigDecimal("120"))));

        assertThatThrownBy(() -> service.saveFixedFeeActs(form)).hasMessageContaining("de două ori");
    }

    @Test
    void actTypeNameIsRequired() {
        assertThatThrownBy(() -> service.createActType("  ")).isInstanceOf(IllegalArgumentException.class);
    }
}
