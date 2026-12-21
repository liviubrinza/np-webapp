package com.brinza.notary.config.properties;

import com.brinza.notary.domain.FeePayer;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@ConfigurationProperties(prefix = "app.fee-schedule")
public record FeeScheduleSeedProperties(BigDecimal transferTaxShortPercent,
                                        BigDecimal transferTaxLongPercent,
                                        int holdingYearsThreshold,
                                        BigDecimal ocpiIndividualPercent,
                                        BigDecimal ocpiLegalEntityPercent,
                                        List<VatRate> vatRates,
                                        List<FixedFeeAct> fixedFeeActs,
                                        Grid defaultGrid,
                                        List<ActType> actTypes) {

    public record VatRate(@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveFrom, BigDecimal ratePercent) {
    }

    public record FixedFeeAct(String name, BigDecimal amount) {
    }

    public record Grid(@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveFrom,
                       BigDecimal minimumFee,
                       List<Bracket> brackets) {
    }

    /** @param upperBound null for the open-ended last bracket */
    public record Bracket(BigDecimal lowerBound, BigDecimal upperBound, BigDecimal fixedAmount, BigDecimal percentage) {
    }

    public record ExtraFee(String name, BigDecimal amount, FeePayer payer) {
    }

    /** @param grids when empty, the act type starts with a copy of {@code defaultGrid} */
    public record ActType(String name,
                          BigDecimal coefficientPercent,
                          boolean coefficientOnFee,
                          boolean coefficientOnTax,
                          boolean coefficientOnOcpi,
                          boolean transferTaxApplicable,
                          boolean kinshipExemptionAllowed,
                          boolean ocpiApplicable,
                          BigDecimal legalReductionPercent,
                          BigDecimal archivingFee,
                          List<ExtraFee> extraFees,
                          List<Grid> grids) {
    }
}
