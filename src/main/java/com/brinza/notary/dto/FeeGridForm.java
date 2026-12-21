package com.brinza.notary.dto;

import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Configurare &gt; Onorarii &gt; Tipuri de acte: one dated grid of an act type. */
public class FeeGridForm {

    private Long id;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate effectiveFrom;
    private BigDecimal minimumFee;
    private List<BracketRow> brackets = new ArrayList<>();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public void setEffectiveFrom(LocalDate effectiveFrom) {
        this.effectiveFrom = effectiveFrom;
    }

    public BigDecimal getMinimumFee() {
        return minimumFee;
    }

    public void setMinimumFee(BigDecimal minimumFee) {
        this.minimumFee = minimumFee;
    }

    public List<BracketRow> getBrackets() {
        return brackets;
    }

    public void setBrackets(List<BracketRow> brackets) {
        this.brackets = brackets;
    }

    public static class BracketRow {

        private BigDecimal lowerBound;
        private BigDecimal upperBound;
        private BigDecimal fixedAmount;
        private BigDecimal percentage;

        public BracketRow() {
        }

        public BracketRow(BigDecimal lowerBound, BigDecimal upperBound, BigDecimal fixedAmount, BigDecimal percentage) {
            this.lowerBound = lowerBound;
            this.upperBound = upperBound;
            this.fixedAmount = fixedAmount;
            this.percentage = percentage;
        }

        /** A row removed in the browser - index gaps in the submitted list bind as these. */
        public boolean isBlank() {
            return lowerBound == null && upperBound == null && fixedAmount == null && percentage == null;
        }

        public BigDecimal getLowerBound() {
            return lowerBound;
        }

        public void setLowerBound(BigDecimal lowerBound) {
            this.lowerBound = lowerBound;
        }

        public BigDecimal getUpperBound() {
            return upperBound;
        }

        public void setUpperBound(BigDecimal upperBound) {
            this.upperBound = upperBound;
        }

        public BigDecimal getFixedAmount() {
            return fixedAmount;
        }

        public void setFixedAmount(BigDecimal fixedAmount) {
            this.fixedAmount = fixedAmount;
        }

        public BigDecimal getPercentage() {
            return percentage;
        }

        public void setPercentage(BigDecimal percentage) {
            this.percentage = percentage;
        }
    }
}
