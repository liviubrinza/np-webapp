package com.brinza.notary.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The Onorarii calculator's output, broken down per buyer and seller with every intermediate value
 * the notary needs to check it. All amounts in lei, rounded half-up to 2 decimals. For a fixed-fee
 * act the grid, base, OCPI and seller fields are null/empty.
 *
 * @param formulaFee fee straight from the bracket formula, before the minimum is applied
 * @param gridFee    max(formulaFee, minimumFee) - the legal minimum fee
 * @param netFee     notary fee after the legal reduction and markup, without the archiving tariff
 * @param archivingFee act type's administering/archiving tariff; VAT is charged on netFee + archivingFee
 * @param ocpi       null when OCPI doesn't apply to the act type
 * @param taxNote    why no transfer tax is due, or null when it is computed in {@code taxLines}
 */
public record FeeCalculationResult(String actName,
                                   boolean fixedFee,
                                   LocalDate actDate,
                                   BigDecimal declaredPrice,
                                   BigDecimal expertiseValue,
                                   BigDecimal baseValue,
                                   BigDecimal coefficientPercent,
                                   BigDecimal feeBase,
                                   LocalDate gridEffectiveFrom,
                                   AppliedBracket bracket,
                                   BigDecimal formulaFee,
                                   BigDecimal minimumFee,
                                   boolean minimumApplied,
                                   BigDecimal gridFee,
                                   BigDecimal legalReductionPercent,
                                   BigDecimal legalReductionAmount,
                                   BigDecimal markupPercent,
                                   BigDecimal markupAmount,
                                   BigDecimal netFee,
                                   BigDecimal archivingFee,
                                   BigDecimal vatPercent,
                                   BigDecimal vat,
                                   BigDecimal ocpiBase,
                                   BigDecimal ocpiPercent,
                                   BigDecimal ocpi,
                                   List<FeeLine> buyerExtraFees,
                                   BigDecimal buyerTotal,
                                   BigDecimal taxBase,
                                   String taxNote,
                                   List<TaxLine> taxLines,
                                   BigDecimal transferTax,
                                   List<FeeLine> sellerExtraFees,
                                   BigDecimal sellerTotal) {

    /** @param upperBound null for the open-ended last bracket */
    public record AppliedBracket(BigDecimal lowerBound, BigDecimal upperBound, BigDecimal fixedAmount,
                                 BigDecimal percentage) {
    }

    public record FeeLine(String name, BigDecimal amount) {
    }

    /** Transfer tax on one share: base x sharePercent% x ratePercent%. */
    public record TaxLine(BigDecimal sharePercent, LocalDate acquiredOn, boolean heldOverThreshold,
                          BigDecimal shareBase, BigDecimal ratePercent, BigDecimal amount) {
    }
}
