package com.brinza.notary.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Configurare &gt; Onorarii &gt; Acte cu onorariu fix: the whole table, saved at once. */
public class FixedFeeActsForm {

    private List<Row> acts = new ArrayList<>();

    public List<Row> getActs() {
        return acts;
    }

    public void setActs(List<Row> acts) {
        this.acts = acts;
    }

    public static class Row {

        private String name;
        private BigDecimal amount;

        public Row() {
        }

        public Row(String name, BigDecimal amount) {
            this.name = name;
            this.amount = amount;
        }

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
    }
}
