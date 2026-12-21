package com.brinza.notary.dto;

import java.time.LocalDate;
import java.util.List;

/** BNR reference rates published on {@code date}. */
public record ExchangeRates(LocalDate date, List<ExchangeRateView> rates) {
}
