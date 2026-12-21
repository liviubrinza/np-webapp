package com.brinza.notary.dto;

import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** The Onorarii calculator's inputs, bound from its GET form. All amounts in lei. */
public class FeeCalculationRequest {

    /** {@code "act-<id>"} for a grid-priced {@code ActType}, {@code "fixed-<id>"} for a {@code FixedFeeAct}. */
    private String act;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate actDate;
    private BigDecimal declaredPrice;
    private BigDecimal expertiseValue;
    private BigDecimal markupPercent;
    private boolean applyLegalReduction;
    private boolean buyerLegalEntity;
    private boolean sellerLegalEntity;
    private boolean kinshipExemption;
    private List<ShareRow> shares = new ArrayList<>();

    public String getAct() {
        return act;
    }

    public void setAct(String act) {
        this.act = act;
    }

    public LocalDate getActDate() {
        return actDate;
    }

    public void setActDate(LocalDate actDate) {
        this.actDate = actDate;
    }

    public BigDecimal getDeclaredPrice() {
        return declaredPrice;
    }

    public void setDeclaredPrice(BigDecimal declaredPrice) {
        this.declaredPrice = declaredPrice;
    }

    public BigDecimal getExpertiseValue() {
        return expertiseValue;
    }

    public void setExpertiseValue(BigDecimal expertiseValue) {
        this.expertiseValue = expertiseValue;
    }

    public BigDecimal getMarkupPercent() {
        return markupPercent;
    }

    public void setMarkupPercent(BigDecimal markupPercent) {
        this.markupPercent = markupPercent;
    }

    public boolean isApplyLegalReduction() {
        return applyLegalReduction;
    }

    public void setApplyLegalReduction(boolean applyLegalReduction) {
        this.applyLegalReduction = applyLegalReduction;
    }

    public boolean isBuyerLegalEntity() {
        return buyerLegalEntity;
    }

    public void setBuyerLegalEntity(boolean buyerLegalEntity) {
        this.buyerLegalEntity = buyerLegalEntity;
    }

    public boolean isSellerLegalEntity() {
        return sellerLegalEntity;
    }

    public void setSellerLegalEntity(boolean sellerLegalEntity) {
        this.sellerLegalEntity = sellerLegalEntity;
    }

    public boolean isKinshipExemption() {
        return kinshipExemption;
    }

    public void setKinshipExemption(boolean kinshipExemption) {
        this.kinshipExemption = kinshipExemption;
    }

    public List<ShareRow> getShares() {
        return shares;
    }

    public void setShares(List<ShareRow> shares) {
        this.shares = shares;
    }

    /** A share of the property the seller acquired on its own date. */
    public static class ShareRow {

        private BigDecimal percent;
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate acquiredOn;

        public ShareRow() {
        }

        public ShareRow(BigDecimal percent, LocalDate acquiredOn) {
            this.percent = percent;
            this.acquiredOn = acquiredOn;
        }

        public boolean isBlank() {
            return percent == null && acquiredOn == null;
        }

        public BigDecimal getPercent() {
            return percent;
        }

        public void setPercent(BigDecimal percent) {
            this.percent = percent;
        }

        public LocalDate getAcquiredOn() {
            return acquiredOn;
        }

        public void setAcquiredOn(LocalDate acquiredOn) {
            this.acquiredOn = acquiredOn;
        }
    }
}
