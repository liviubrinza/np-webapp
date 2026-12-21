package com.brinza.notary.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The Utilitare &gt; Număr autentic pop-up: who the reserved number's document is for. */
public class AuthenticNumberReservationForm {

    /** Control-digit weights of the Romanian CNP (first 12 digits). */
    private static final int[] CNP_WEIGHTS = {2, 7, 9, 1, 4, 6, 3, 5, 8, 2, 7, 9};

    // '|' separates the fields of a line in the year's .txt file.
    @NotBlank(message = "Numele este obligatoriu.")
    @Size(max = 200, message = "Numele poate avea cel mult 200 de caractere.")
    @Pattern(regexp = "[^|\\p{Cntrl}]*", message = "Numele nu poate conține caracterul |.")
    private String clientName;

    @NotBlank(message = "CNP-ul este obligatoriu.")
    private String cnp;

    public String getClientName() {
        return clientName;
    }

    public void setClientName(String clientName) {
        this.clientName = clientName;
    }

    public String getCnp() {
        return cnp;
    }

    public void setCnp(String cnp) {
        this.cnp = cnp;
    }

    /** A blank CNP is reported by {@code @NotBlank} alone. */
    @AssertTrue(message = "CNP-ul nu este valid (13 cifre, cu cifra de control corectă).")
    public boolean isCnpValid() {
        return cnp == null || cnp.isBlank() || isValidCnp(cnp.strip());
    }

    /** 13 digits whose last one is the control digit: weighted sum of the first 12 mod 11, 10 counting as 1. */
    public static boolean isValidCnp(String cnp) {
        if (cnp == null || !cnp.matches("\\d{13}")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < CNP_WEIGHTS.length; i++) {
            sum += (cnp.charAt(i) - '0') * CNP_WEIGHTS[i];
        }
        int control = sum % 11 == 10 ? 1 : sum % 11;
        return control == cnp.charAt(12) - '0';
    }
}
