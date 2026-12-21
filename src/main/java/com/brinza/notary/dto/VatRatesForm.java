package com.brinza.notary.dto;

import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Configurare &gt; Onorarii &gt; TVA: the dated VAT rate history, saved at once. */
public class VatRatesForm {

    private List<Row> rates = new ArrayList<>();

    public List<Row> getRates() {
        return rates;
    }

    public void setRates(List<Row> rates) {
        this.rates = rates;
    }

    public static class Row {

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate effectiveFrom;
        private BigDecimal ratePercent;

        public Row() {
        }

        public Row(LocalDate effectiveFrom, BigDecimal ratePercent) {
            this.effectiveFrom = effectiveFrom;
            this.ratePercent = ratePercent;
        }

        public boolean isBlank() {
            return effectiveFrom == null && ratePercent == null;
        }

        public LocalDate getEffectiveFrom() {
            return effectiveFrom;
        }

        public void setEffectiveFrom(LocalDate effectiveFrom) {
            this.effectiveFrom = effectiveFrom;
        }

        public BigDecimal getRatePercent() {
            return ratePercent;
        }

        public void setRatePercent(BigDecimal ratePercent) {
            this.ratePercent = ratePercent;
        }
    }
}
