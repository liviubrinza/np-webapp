package com.brinza.notary.service;

import com.brinza.notary.dto.ExchangeRateView;
import com.brinza.notary.dto.ExchangeRates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reads the National Bank of Romania's daily reference rates (Utilitare &gt; Curs valutar) from
 * its public XML feed, {@code https://curs.bnr.ro/nbrfxrates.xml} - published each banking day
 * shortly after 13:00. A successful result is kept in memory for {@link #CACHE_DURATION}, so
 * page views within that hour don't call BNR again; a failed fetch isn't cached, so the next view
 * retries. {@link #refreshRates()} (the tab's "Actualizează" button) skips the cache, e.g. to pick
 * up the day's rates right after BNR publishes them.
 */
@Service
public class ExchangeRateService {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateService.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    static final List<String> CURRENCIES = List.of("EUR", "USD", "HUF");
    static final Duration CACHE_DURATION = Duration.ofHours(1);
    /** certSIGN ROOT CA G2, SHA-256 65:7C:FE:2F:A7:3F:AA:38:46:25:71:F3:32:A2:36:3A:46:FC:E7:02:09:51:71:07:02:CD:FB:B6:EE:DA:33:05. */
    static final String BNR_ROOT_CA = "/certs/certsign-root-ca-g2.pem";

    private final RestClient restClient;
    private final Clock clock;
    private volatile CachedRates cached;

    public ExchangeRateService() {
        this(defaultRestClient(), Clock.systemDefaultZone());
    }

    ExchangeRateService(RestClient restClient, Clock clock) {
        this.restClient = restClient;
        this.clock = clock;
    }

    private static RestClient defaultRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .sslContext(bnrSslContext())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(TIMEOUT);
        return RestClient.builder()
                .baseUrl("https://curs.bnr.ro")
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * TLS for this client only: Java's default trusted CAs plus {@link #BNR_ROOT_CA}.
     * {@code curs.bnr.ro}'s chain ends at the Romanian "certSIGN ROOT CA G2" (valid until 2042),
     * which operating-system CA lists include but the JDK's own {@code cacerts} does not - so on a
     * JDK using its built-in list (e.g. Temurin on Windows, the eclipse-temurin Docker image)
     * every fetch failed with "PKIX path building failed". Trusting the root, not BNR's own
     * certificate, means BNR's routine certificate renewals need no change here.
     */
    private static SSLContext bnrSslContext() {
        try {
            TrustManagerFactory trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagerFactory.init(bnrTrustStore(defaultTrustedCas()));
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustManagerFactory.getTrustManagers(), null);
            return sslContext;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not set up TLS for the BNR exchange-rate client", e);
        }
    }

    /** The CAs Java trusts by default (whatever {@code cacerts} / {@code javax.net.ssl.trustStore} provides). */
    private static List<X509Certificate> defaultTrustedCas() throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        List<X509Certificate> cas = new ArrayList<>();
        for (TrustManager trustManager : factory.getTrustManagers()) {
            if (trustManager instanceof X509TrustManager x509) {
                cas.addAll(List.of(x509.getAcceptedIssuers()));
            }
        }
        return cas;
    }

    /** A trust store holding {@code defaultCas} plus the bundled certSIGN root. */
    static KeyStore bnrTrustStore(List<X509Certificate> defaultCas) throws GeneralSecurityException {
        KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
        try {
            trustStore.load(null, null);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create an empty trust store", e);
        }
        for (int i = 0; i < defaultCas.size(); i++) {
            trustStore.setCertificateEntry("default-" + i, defaultCas.get(i));
        }
        trustStore.setCertificateEntry("certsign-root-ca-g2", bnrRootCa());
        return trustStore;
    }

    static X509Certificate bnrRootCa() throws CertificateException {
        try (InputStream pem = ExchangeRateService.class.getResourceAsStream(BNR_ROOT_CA)) {
            if (pem == null) {
                throw new IllegalStateException("Missing bundled certificate " + BNR_ROOT_CA);
            }
            return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(pem);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read bundled certificate " + BNR_ROOT_CA, e);
        }
    }

    /** Current EUR/USD/HUF rates, or empty if BNR couldn't be reached or answered unexpectedly. */
    public Optional<ExchangeRates> fetchCurrentRates() {
        CachedRates current = cached;
        Instant now = clock.instant();
        if (current != null && now.isBefore(current.fetchedAt().plus(CACHE_DURATION))) {
            return Optional.of(current.rates());
        }
        return fetchFromBnr();
    }

    /**
     * Fetches from BNR regardless of the cache. On success the cache is replaced (and its hour
     * restarts); on failure the previously cached rates are kept untouched.
     *
     * @return whether the fetch succeeded
     */
    public boolean refreshRates() {
        return fetchFromBnr().isPresent();
    }

    private Optional<ExchangeRates> fetchFromBnr() {
        Instant now = clock.instant();
        try {
            String xml = restClient.get().uri("/nbrfxrates.xml").retrieve().body(String.class);
            ExchangeRates rates = parse(xml);
            cached = new CachedRates(rates, now);
            return Optional.of(rates);
        } catch (RestClientException | IllegalArgumentException e) {
            log.warn("Could not load BNR exchange rates: {}", e.getMessage());
            return Optional.empty();
        }
    }

    static ExchangeRates parse(String xml) {
        if (xml == null || xml.isBlank()) {
            throw new IllegalArgumentException("Empty BNR response");
        }
        Document document = parseXml(xml);
        Element cube = firstElement(document, "Cube");
        LocalDate date;
        try {
            date = LocalDate.parse(cube.getAttribute("date"));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid BNR rate date: " + cube.getAttribute("date"), e);
        }
        NodeList rateNodes = cube.getElementsByTagNameNS("*", "Rate");
        List<ExchangeRateView> rates = new ArrayList<>();
        for (String currency : CURRENCIES) {
            for (int i = 0; i < rateNodes.getLength(); i++) {
                Element rate = (Element) rateNodes.item(i);
                if (currency.equals(rate.getAttribute("currency"))) {
                    String multiplier = rate.getAttribute("multiplier");
                    rates.add(new ExchangeRateView(currency,
                            multiplier.isEmpty() ? 1 : Integer.parseInt(multiplier),
                            new BigDecimal(rate.getTextContent().trim())));
                }
            }
        }
        if (rates.size() != CURRENCIES.size()) {
            throw new IllegalArgumentException("BNR response is missing one of " + CURRENCIES);
        }
        return new ExchangeRates(date, rates);
    }

    private static Document parseXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            // No DTDs or external entities: the feed never uses them, and refusing them rules out XXE.
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new IllegalArgumentException("Unreadable BNR response: " + e.getMessage(), e);
        }
    }

    private record CachedRates(ExchangeRates rates, Instant fetchedAt) {
    }

    private static Element firstElement(Document document, String localName) {
        NodeList nodes = document.getElementsByTagNameNS("*", localName);
        if (nodes.getLength() == 0) {
            throw new IllegalArgumentException("BNR response has no <" + localName + "> element");
        }
        return (Element) nodes.item(0);
    }
}
