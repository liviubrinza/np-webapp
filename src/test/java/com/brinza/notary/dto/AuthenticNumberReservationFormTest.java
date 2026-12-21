package com.brinza.notary.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AuthenticNumberReservationFormTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private Set<ConstraintViolation<AuthenticNumberReservationForm>> validate(String name, String cnp) {
        AuthenticNumberReservationForm form = new AuthenticNumberReservationForm();
        form.setClientName(name);
        form.setCnp(cnp);
        return validator.validate(form);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1800101221144", "2851231123454", "5000101123457"})
    void acceptsValidCnps(String cnp) {
        assertThat(AuthenticNumberReservationForm.isValidCnp(cnp)).isTrue();
        assertThat(validate("Ion Popescu", cnp)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1800101221145", "180010122114", "18001012211444", "18001012211a4", ""})
    void rejectsInvalidCnps(String cnp) {
        assertThat(AuthenticNumberReservationForm.isValidCnp(cnp)).isFalse();
    }

    @Test
    void wrongControlDigitIsReported() {
        assertThat(validate("Ion Popescu", "1800101221145"))
                .extracting(ConstraintViolation::getMessage)
                .containsExactly("CNP-ul nu este valid (13 cifre, cu cifra de control corectă).");
    }

    @Test
    void bothFieldsAreRequired() {
        assertThat(validate(" ", " "))
                .extracting(ConstraintViolation::getMessage)
                .containsExactlyInAnyOrder("Numele este obligatoriu.", "CNP-ul este obligatoriu.");
    }

    @Test
    void nameCannotContainTheFileFieldSeparator() {
        assertThat(validate("Ion | Popescu", "1800101221144")).hasSize(1);
    }
}
