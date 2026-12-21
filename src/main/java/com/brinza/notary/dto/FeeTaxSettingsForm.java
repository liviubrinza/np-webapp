package com.brinza.notary.dto;

import java.math.BigDecimal;

/** Configurare &gt; Onorarii &gt; Impozit și OCPI. */
public class FeeTaxSettingsForm {

    private BigDecimal transferTaxShortPercent;
    private BigDecimal transferTaxLongPercent;
    private Integer holdingYearsThreshold;
    private BigDecimal ocpiIndividualPercent;
    private BigDecimal ocpiLegalEntityPercent;

    public BigDecimal getTransferTaxShortPercent() {
        return transferTaxShortPercent;
    }

    public void setTransferTaxShortPercent(BigDecimal transferTaxShortPercent) {
        this.transferTaxShortPercent = transferTaxShortPercent;
    }

    public BigDecimal getTransferTaxLongPercent() {
        return transferTaxLongPercent;
    }

    public void setTransferTaxLongPercent(BigDecimal transferTaxLongPercent) {
        this.transferTaxLongPercent = transferTaxLongPercent;
    }

    public Integer getHoldingYearsThreshold() {
        return holdingYearsThreshold;
    }

    public void setHoldingYearsThreshold(Integer holdingYearsThreshold) {
        this.holdingYearsThreshold = holdingYearsThreshold;
    }

    public BigDecimal getOcpiIndividualPercent() {
        return ocpiIndividualPercent;
    }

    public void setOcpiIndividualPercent(BigDecimal ocpiIndividualPercent) {
        this.ocpiIndividualPercent = ocpiIndividualPercent;
    }

    public BigDecimal getOcpiLegalEntityPercent() {
        return ocpiLegalEntityPercent;
    }

    public void setOcpiLegalEntityPercent(BigDecimal ocpiLegalEntityPercent) {
        this.ocpiLegalEntityPercent = ocpiLegalEntityPercent;
    }
}
