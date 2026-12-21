package com.brinza.notary.dto;

import java.math.BigDecimal;

/** {@code multiplier} units of {@code currency} are worth {@code rate} lei (BNR quotes e.g. HUF per 100). */
public record ExchangeRateView(String currency, int multiplier, BigDecimal rate) {
}
