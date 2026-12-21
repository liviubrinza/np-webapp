package com.brinza.notary.dto;

import java.time.LocalDate;

/** What the reservation pop-up shows: the number held for the current user until they complete or cancel. */
public record AuthenticNumberReservationView(Long documentTypeId, String documentTypeName, int number, LocalDate date) {
}
