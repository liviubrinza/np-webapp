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

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.net.http.HttpClient;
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
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        requestFactory.setReadTimeout(TIMEOUT);
        return RestClient.builder()
                .baseUrl("https://curs.bnr.ro")
                .requestFactory(requestFactory)
                .build();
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
