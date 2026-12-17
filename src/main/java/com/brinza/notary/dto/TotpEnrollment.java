package com.brinza.notary.dto;

/** A pending TOTP enrollment: the Base32 secret (for manual entry) and its QR code as a data URI. */
public record TotpEnrollment(String secret, String qrDataUri) {
}
