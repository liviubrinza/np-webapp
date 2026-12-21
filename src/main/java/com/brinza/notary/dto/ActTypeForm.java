package com.brinza.notary.dto;

import com.brinza.notary.domain.FeePayer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Configurare &gt; Onorarii &gt; Tipuri de acte: an act type's own settings and extra fees. */
public class ActTypeForm {

    private String name;
    private BigDecimal coefficientPercent;
    private boolean coefficientOnFee;
    private boolean coefficientOnTax;
    private boolean coefficientOnOcpi;
    private boolean transferTaxApplicable;
    private boolean kinshipExemptionAllowed;
    private boolean ocpiApplicable;
    private BigDecimal legalReductionPercent;
    private BigDecimal archivingFee;
    private List<ExtraFeeRow> extraFees = new ArrayList<>();

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BigDecimal getCoefficientPercent() {
        return coefficientPercent;
    }

    public void setCoefficientPercent(BigDecimal coefficientPercent) {
        this.coefficientPercent = coefficientPercent;
    }

    public boolean isCoefficientOnFee() {
        return coefficientOnFee;
    }

    public void setCoefficientOnFee(boolean coefficientOnFee) {
        this.coefficientOnFee = coefficientOnFee;
    }

    public boolean isCoefficientOnTax() {
        return coefficientOnTax;
    }

    public void setCoefficientOnTax(boolean coefficientOnTax) {
        this.coefficientOnTax = coefficientOnTax;
    }

    public boolean isCoefficientOnOcpi() {
        return coefficientOnOcpi;
    }

    public void setCoefficientOnOcpi(boolean coefficientOnOcpi) {
        this.coefficientOnOcpi = coefficientOnOcpi;
    }

    public boolean isTransferTaxApplicable() {
        return transferTaxApplicable;
    }

    public void setTransferTaxApplicable(boolean transferTaxApplicable) {
        this.transferTaxApplicable = transferTaxApplicable;
    }

    public boolean isKinshipExemptionAllowed() {
        return kinshipExemptionAllowed;
    }

    public void setKinshipExemptionAllowed(boolean kinshipExemptionAllowed) {
        this.kinshipExemptionAllowed = kinshipExemptionAllowed;
    }

    public boolean isOcpiApplicable() {
        return ocpiApplicable;
    }

    public void setOcpiApplicable(boolean ocpiApplicable) {
        this.ocpiApplicable = ocpiApplicable;
    }

    public BigDecimal getLegalReductionPercent() {
        return legalReductionPercent;
    }

    public void setLegalReductionPercent(BigDecimal legalReductionPercent) {
        this.legalReductionPercent = legalReductionPercent;
    }

    public BigDecimal getArchivingFee() {
        return archivingFee;
    }

    public void setArchivingFee(BigDecimal archivingFee) {
        this.archivingFee = archivingFee;
    }

    public List<ExtraFeeRow> getExtraFees() {
        return extraFees;
    }

    public void setExtraFees(List<ExtraFeeRow> extraFees) {
        this.extraFees = extraFees;
    }

    public static class ExtraFeeRow {

        private String name;
        private BigDecimal amount;
        private FeePayer payer;

        public ExtraFeeRow() {
        }

        public ExtraFeeRow(String name, BigDecimal amount, FeePayer payer) {
            this.name = name;
            this.amount = amount;
            this.payer = payer;
        }

        /** A row removed in the browser - index gaps in the submitted list bind as these. */
        public boolean isBlank() {
            return (name == null || name.isBlank()) && amount == null;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public void setAmount(BigDecimal amount) {
            this.amount = amount;
        }

        public FeePayer getPayer() {
            return payer;
        }

        public void setPayer(FeePayer payer) {
            this.payer = payer;
        }
    }
}
