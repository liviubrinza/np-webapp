package com.brinza.notary.service;

import com.brinza.notary.dto.ExchangeRateView;
import com.brinza.notary.dto.ExchangeRates;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.io.InputStream;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertPathValidator;
import java.security.cert.CertPathValidatorException;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExchangeRateServiceTest {

    // Trimmed copy of the real feed (namespaced, HUF quoted per 100 units).
    private static final String BNR_XML = """
            <?xml version="1.0" encoding="utf-8"?>
            <DataSet xmlns="https://www.bnr.ro/xsd" xmlns:xsi="https://www.w3.org/2001/XMLSchema-instance">
              <Header><Publisher>National Bank of Romania</Publisher><PublishingDate>2026-12-18</PublishingDate>
                <MessageType>DR</MessageType></Header>
              <Body><Subject>Reference rates</Subject><OrigCurrency>RON</OrigCurrency>
                <Cube date="2026-12-18">
                  <Rate currency="CHF">5.7539</Rate>
                  <Rate currency="EUR">5.3491</Rate>
                  <Rate currency="HUF" multiplier="100">1.4616</Rate>
                  <Rate currency="USD">4.9910</Rate>
                </Cube>
              </Body>
            </DataSet>
            """;

    @Test
    void parseReturnsEurUsdHufInThatOrderWithMultipliers() {
        ExchangeRates rates = ExchangeRateService.parse(BNR_XML);

        assertThat(rates.date()).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(rates.rates()).containsExactly(
                new ExchangeRateView("EUR", 1, new BigDecimal("5.3491")),
                new ExchangeRateView("USD", 1, new BigDecimal("4.9910")),
                new ExchangeRateView("HUF", 100, new BigDecimal("1.4616")));
    }

    @Test
    void parseRejectsResponseMissingARequiredCurrency() {
        String withoutUsd = BNR_XML.replace("<Rate currency=\"USD\">4.9910</Rate>", "");

        assertThatThrownBy(() -> ExchangeRateService.parse(withoutUsd)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parseRejectsNonXmlResponse() {
        assertThatThrownBy(() -> ExchangeRateService.parse("<!doctype html><html><body>BNR</body></html>"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parseRefusesDoctypeSoExternalEntitiesCanNeverBeResolved() {
        String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE DataSet [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <DataSet><Body><Cube date="2026-12-18"><Rate currency="EUR">&xxe;</Rate></Cube></Body></DataSet>
                """;

        assertThatThrownBy(() -> ExchangeRateService.parse(xxe)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fetchCurrentRatesIsEmptyWhenBnrIsUnreachable() {
        RestClient restClient = mock(RestClient.class);
        doThrow(new ResourceAccessException("timeout")).when(restClient).get();

        assertThat(new ExchangeRateService(restClient, Clock.systemDefaultZone()).fetchCurrentRates()).isEmpty();
    }

    @Test
    void ratesAreReusedForAnHourThenFetchedAgain() {
        RestClient restClient = mock(RestClient.class, RETURNS_DEEP_STUBS);
        when(restClient.get().uri("/nbrfxrates.xml").retrieve().body(String.class)).thenReturn(BNR_XML);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T10:00:00Z"));
        ExchangeRateService service = new ExchangeRateService(restClient, clock);

        assertThat(service.fetchCurrentRates()).isPresent();
        clock.advance(Duration.ofMinutes(59));
        assertThat(service.fetchCurrentRates()).isPresent();
        verify(restClient.get().uri("/nbrfxrates.xml").retrieve(), times(1)).body(String.class);

        clock.advance(Duration.ofMinutes(1));
        assertThat(service.fetchCurrentRates()).isPresent();
        verify(restClient.get().uri("/nbrfxrates.xml").retrieve(), times(2)).body(String.class);
    }

    @Test
    void failedFetchIsNotCachedSoTheNextViewRetries() {
        RestClient restClient = mock(RestClient.class, RETURNS_DEEP_STUBS);
        when(restClient.get().uri("/nbrfxrates.xml").retrieve().body(String.class))
                .thenThrow(new ResourceAccessException("timeout"))
                .thenReturn(BNR_XML);
        ExchangeRateService service = new ExchangeRateService(restClient, Clock.systemDefaultZone());

        assertThat(service.fetchCurrentRates()).isEmpty();
        assertThat(service.fetchCurrentRates()).isPresent();
    }

    @Test
    void refreshBypassesTheCacheAndRestartsItsHour() {
        RestClient restClient = mock(RestClient.class, RETURNS_DEEP_STUBS);
        String nextDayXml = BNR_XML.replace("2026-12-18", "2026-12-21");
        when(restClient.get().uri("/nbrfxrates.xml").retrieve().body(String.class)).thenReturn(BNR_XML, nextDayXml);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T10:00:00Z"));
        ExchangeRateService service = new ExchangeRateService(restClient, clock);
        service.fetchCurrentRates();

        clock.advance(Duration.ofMinutes(10));
        assertThat(service.refreshRates()).isTrue();
        assertThat(service.fetchCurrentRates().orElseThrow().date()).isEqualTo(LocalDate.of(2026, 12, 21));

        // still cached 59 minutes after the refresh (69 after the first fetch)
        clock.advance(Duration.ofMinutes(59));
        service.fetchCurrentRates();
        verify(restClient.get().uri("/nbrfxrates.xml").retrieve(), times(2)).body(String.class);
    }

    @Test
    void failedRefreshKeepsPreviouslyCachedRates() {
        RestClient restClient = mock(RestClient.class, RETURNS_DEEP_STUBS);
        when(restClient.get().uri("/nbrfxrates.xml").retrieve().body(String.class))
                .thenReturn(BNR_XML)
                .thenThrow(new ResourceAccessException("timeout"));
        ExchangeRateService service = new ExchangeRateService(restClient, Clock.systemDefaultZone());
        service.fetchCurrentRates();

        assertThat(service.refreshRates()).isFalse();
        assertThat(service.fetchCurrentRates().orElseThrow().date()).isEqualTo(LocalDate.of(2026, 12, 18));
    }

    // ---- TLS: bundled certSIGN root (see ExchangeRateService#bnrSslContext) ----

    @Test
    void bundledRootIsCertSignRootCaG2() throws Exception {
        X509Certificate root = ExchangeRateService.bnrRootCa();

        assertThat(root.getSubjectX500Principal().getName()).contains("OU=certSIGN ROOT CA G2");
        assertThat(HexFormat.ofDelimiter(":").withUpperCase()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(root.getEncoded())))
                .isEqualTo("65:7C:FE:2F:A7:3F:AA:38:46:25:71:F3:32:A2:36:3A:46:FC:E7:02:09:51:71:07:02:CD:FB:B6:EE:DA:33:05");
    }

    @Test
    void bundledRootAloneValidatesBnrsIntermediate() throws Exception {
        // No default CAs at all - mimics a JDK whose cacerts lacks certSIGN (the Windows server).
        assertThatCode(() -> validateBnrIntermediate(ExchangeRateService.bnrTrustStore(List.of())))
                .doesNotThrowAnyException();
    }

    @Test
    void withoutTheBundledRootBnrsChainIsRejected() throws Exception {
        KeyStore otherCaOnly = KeyStore.getInstance(KeyStore.getDefaultType());
        otherCaOnly.load(null, null);
        otherCaOnly.setCertificateEntry("other", unrelatedCa());

        assertThatThrownBy(() -> validateBnrIntermediate(otherCaOnly)).isInstanceOf(CertPathValidatorException.class);
    }

    @Test
    void javasDefaultCasAreKept() throws Exception {
        X509Certificate defaultCa = unrelatedCa();

        KeyStore trustStore = ExchangeRateService.bnrTrustStore(List.of(defaultCa));

        assertThat(trustStore.getCertificateAlias(defaultCa)).isNotNull();
        assertThat(trustStore.containsAlias("certsign-root-ca-g2")).isTrue();
    }

    /** PKIX-validates BNR's intermediate (certSIGN Web CA G2) at a fixed date inside every certificate's validity. */
    private static void validateBnrIntermediate(KeyStore trustStore) throws Exception {
        X509Certificate intermediate;
        try (InputStream pem = ExchangeRateServiceTest.class.getResourceAsStream("/certs/certsign-web-ca-g2.pem")) {
            intermediate = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(pem);
        }
        PKIXParameters parameters = new PKIXParameters(trustStore);
        parameters.setRevocationEnabled(false);
        parameters.setDate(Date.from(Instant.parse("2027-01-01T00:00:00Z")));
        CertPathValidator.getInstance("PKIX").validate(
                CertificateFactory.getInstance("X.509").generateCertPath(List.of(intermediate)), parameters);
    }

    /** Some CA from Java's default trust list other than certSIGN's. */
    private static X509Certificate unrelatedCa() throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        X509TrustManager defaults = (X509TrustManager) factory.getTrustManagers()[0];
        return Arrays.stream(defaults.getAcceptedIssuers())
                .filter(ca -> !ca.getSubjectX500Principal().getName().contains("certSIGN"))
                .findFirst()
                .orElseThrow();
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
