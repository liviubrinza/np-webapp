package com.brinza.notary.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * App-wide rule: numbers are always written 1,234,567.89 - ',' groups thousands, '.' separates the
 * fractional part - in every template and script, whatever the page's language or the browser's
 * locale. Inputs are js-number text inputs (static/js/number-input.js) whose separators the server
 * strips again ({@link GroupedNumberBindingAdvice}).
 */
class NumberFormattingConventionTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path SCRIPTS = Path.of("src/main/resources/static/js");
    /** formatDecimal(value, minIntegerDigits, thousandsType, decimals, decimalPointType) - the last two type arguments. */
    private static final Pattern DECIMAL_TYPES = Pattern.compile("'(\\w+)',\\s*\\d+,\\s*'(\\w+)'\\)");
    /** formatInteger(value, minIntegerDigits, thousandsType) - the thousands type, when given. */
    private static final Pattern INTEGER_THOUSANDS_TYPE = Pattern.compile("^[^']*?,\\s*\\d+\\s*,\\s*'(\\w+)'\\)");

    @Test
    void noNativeNumberInputs() throws IOException {
        // A native number input formats (or refuses) separators by the browser's locale.
        forEachFile(TEMPLATES, (path, source) -> assertThat(source).as(path.toString()).doesNotContain("type=\"number\""));
    }

    @Test
    void formatDecimalAlwaysGroupsWithCommaAndUsesPointForDecimals() throws IOException {
        forEachFile(TEMPLATES, (path, source) -> {
            Matcher call = Pattern.compile("#numbers\\.formatDecimal\\(").matcher(source);
            while (call.find()) {
                String rest = source.substring(call.end(), Math.min(source.length(), call.end() + 200));
                Matcher types = DECIMAL_TYPES.matcher(rest);
                assertThat(types.find()).as("%s: formatDecimal without explicit separators: %s", path, rest).isTrue();
                assertThat(types.group(1) + "/" + types.group(2)).as("%s: %s", path, rest).isEqualTo("COMMA/POINT");
            }
        });
    }

    @Test
    void formatIntegerGroupsWithCommaWhenItGroups() throws IOException {
        forEachFile(TEMPLATES, (path, source) -> {
            Matcher call = Pattern.compile("#numbers\\.formatInteger\\(").matcher(source);
            while (call.find()) {
                String rest = source.substring(call.end(), Math.min(source.length(), call.end() + 200));
                Matcher type = INTEGER_THOUSANDS_TYPE.matcher(rest);
                if (type.find()) {
                    assertThat(type.group(1)).as("%s: %s", path, rest).isEqualTo("COMMA");
                }
            }
        });
    }

    @Test
    void noDecimalCommaTricks() throws IOException {
        forEachFile(TEMPLATES, (path, source) -> assertThat(source).as(path.toString())
                .doesNotContainPattern("'\\.'\\s*,\\s*','")
                .doesNotContainPattern("'(WHITESPACE|DEFAULT|APOSTROPHE)'"));
    }

    @Test
    void javascriptNumberFormattingIsPinnedToEnUs() throws IOException {
        for (Path root : List.of(TEMPLATES, SCRIPTS)) {
            forEachFile(root, (path, source) -> {
                Matcher intl = Pattern.compile("Intl\\.NumberFormat\\(\\s*'([^']*)'").matcher(source);
                while (intl.find()) {
                    assertThat(intl.group(1)).as(path.toString()).isEqualTo("en-US");
                }
                assertThat(source).as("%s: Intl.NumberFormat needs an explicit locale", path)
                        .doesNotContainPattern("Intl\\.NumberFormat\\(\\s*\\)")
                        .doesNotContainPattern("toLocaleString\\(\\s*\\)");
                if (source.contains("new Chart(")) {
                    assertThat(source).as("%s: Chart.js formats ticks by the browser locale unless told", path)
                            .contains("locale: 'en-US'");
                }
            });
        }
    }

    @Test
    void everyPageWithNumericInputsLoadsTheFormatter() throws IOException {
        forEachFile(TEMPLATES, (path, source) -> {
            if (source.contains("js-number")) {
                assertThat(source).as(path.toString()).contains("@{/js/number-input.js}");
            }
        });
    }

    private interface FileCheck {
        void check(Path path, String source) throws IOException;
    }

    private static void forEachFile(Path root, FileCheck check) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                check.check(path, Files.readString(path));
            }
        }
    }
}
