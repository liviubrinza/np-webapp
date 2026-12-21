/*
 * App-wide number format: every numeric input is a text input with class js-number, formatted
 * as 1,234,567.89 - ',' thousands separator, '.' before the fractional part - on page load and
 * while the user types. Each input says how many decimals it takes (data-decimals) and how many
 * integer digits (data-max-integer). Only digits and the first '.' are kept; a typed ',' is
 * dropped, since the thousands separators are inserted automatically. The server strips the
 * separators again when binding (GroupedNumberBindingAdvice). Page scripts that react to these
 * inputs should listen on document, registered after this file, so they see the formatted value.
 */
(function () {
    function formatNumber(raw, decimals, maxIntegerDigits) {
        var cleaned = raw.replace(/[^0-9.]/g, '');
        var dotIndex = cleaned.indexOf('.');
        var integerDigits = (dotIndex < 0 ? cleaned : cleaned.slice(0, dotIndex)).slice(0, maxIntegerDigits);
        var grouped = integerDigits.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
        if (dotIndex < 0 || decimals === 0) {
            return grouped;
        }
        return grouped + '.' + cleaned.slice(dotIndex + 1).replace(/\./g, '').slice(0, decimals);
    }

    // Number of digits/'.' before position, so the caret stays put while commas shift around it.
    function significantCharsBefore(text, position) {
        return text.slice(0, position).replace(/[^0-9.]/g, '').length;
    }

    function positionAfterSignificantChars(text, count) {
        if (count === 0) {
            return 0;
        }
        var seen = 0;
        for (var i = 0; i < text.length; i++) {
            if (/[0-9.]/.test(text.charAt(i))) {
                seen++;
                if (seen === count) {
                    return i + 1;
                }
            }
        }
        return text.length;
    }

    function reformat(input, keepCaret) {
        var formatted = formatNumber(input.value,
            parseInt(input.dataset.decimals || '2', 10),
            parseInt(input.dataset.maxInteger || '12', 10));
        if (formatted === input.value) {
            return;
        }
        if (keepCaret) {
            var keep = significantCharsBefore(input.value, input.selectionStart);
            input.value = formatted;
            var caret = positionAfterSignificantChars(formatted, keep);
            input.setSelectionRange(caret, caret);
        } else {
            input.value = formatted;
        }
    }

    document.querySelectorAll('input.js-number').forEach(function (input) {
        reformat(input, false);
    });
    // Delegated, so rows added later with "+ Adaugă" are formatted too.
    document.addEventListener('input', function (event) {
        if (event.target.matches && event.target.matches('input.js-number')) {
            reformat(event.target, true);
        }
    });
})();
