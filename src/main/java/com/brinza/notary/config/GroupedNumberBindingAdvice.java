package com.brinza.notary.config;

import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;

import java.beans.PropertyEditorSupport;
import java.math.BigDecimal;
import java.util.function.Function;

/**
 * App-wide number convention: numbers are written {@code 1,234,567.89} - ',' groups thousands,
 * '.' separates the fractional part - everywhere they are shown or typed (numeric inputs format
 * themselves via {@code static/js/number-input.js}). This binder is the receiving end: it drops
 * the thousands separators before binding {@link BigDecimal}, {@link Integer} and {@code int}
 * values, for form fields and request parameters alike. Anything that still isn't a number fails
 * to bind as before.
 */
@ControllerAdvice
public class GroupedNumberBindingAdvice {

    @InitBinder
    void acceptThousandsSeparators(WebDataBinder binder) {
        binder.registerCustomEditor(BigDecimal.class, new GroupedNumberEditor(BigDecimal::new, true));
        binder.registerCustomEditor(Integer.class, new GroupedNumberEditor(Integer::valueOf, true));
        binder.registerCustomEditor(int.class, new GroupedNumberEditor(Integer::valueOf, false));
    }

    /** Parses "20,000.50" (or "20000.50") with {@code parser}; blank binds as null where allowed. */
    static final class GroupedNumberEditor extends PropertyEditorSupport {

        private final Function<String, ? extends Number> parser;
        private final boolean allowEmpty;

        GroupedNumberEditor(Function<String, ? extends Number> parser, boolean allowEmpty) {
            this.parser = parser;
            this.allowEmpty = allowEmpty;
        }

        @Override
        public void setAsText(String text) {
            String digits = text == null ? "" : text.replace(",", "").trim();
            if (digits.isEmpty()) {
                if (!allowEmpty) {
                    throw new IllegalArgumentException("A number is required");
                }
                setValue(null);
                return;
            }
            try {
                setValue(parser.apply(digits));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Not a number: " + text, e);
            }
        }

        @Override
        public String getAsText() {
            Object value = getValue();
            return value instanceof BigDecimal decimal ? decimal.toPlainString() : value == null ? "" : value.toString();
        }
    }
}
