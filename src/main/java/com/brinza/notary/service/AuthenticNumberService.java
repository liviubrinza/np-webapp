package com.brinza.notary.service;

import com.brinza.notary.domain.AuthenticDocumentType;
import com.brinza.notary.domain.AuthenticNumberCounter;
import com.brinza.notary.dto.AuthenticNumberReservationView;
import com.brinza.notary.dto.AuthenticNumberRowView;
import com.brinza.notary.repository.AuthenticDocumentTypeRepository;
import com.brinza.notary.repository.AuthenticNumberCounterRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Authentic numbers: one counter per document type and calendar year, starting at 1. Every reserved
 * number is appended as a line to {@code <app.storage.authentic-numbers-dir>/<year>/<type>.txt}.
 *
 * <p>Pressing Rezervă locks the type for the user (in memory, single instance) so nobody else can take
 * the same number while the pop-up is being filled in; the lock ends when the reservation is completed
 * or cancelled, or after {@link #LOCK_TIMEOUT} if the user just walks away.
 *
 * <p>A new year needs no reset: its counters don't exist yet, so they start at 1. The year's folder and
 * empty files are created at midnight on January 1st, and on startup in case the app was down then.
 */
@org.springframework.stereotype.Service
public class AuthenticNumberService {

    private static final Logger log = LoggerFactory.getLogger(AuthenticNumberService.class);

    static final Duration LOCK_TIMEOUT = Duration.ofMinutes(5);
    private static final DateTimeFormatter LINE_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    /** Characters a Windows or Linux file name can't hold, since the type's name is its file's name. */
    private static final Pattern INVALID_FILE_NAME_CHARS = Pattern.compile("[<>:\"/\\\\|?*\\p{Cntrl}]");

    private final AuthenticDocumentTypeRepository documentTypeRepository;
    private final AuthenticNumberCounterRepository counterRepository;
    private final Path root;
    private final Clock clock;
    private final Map<Long, Lock> locks = new ConcurrentHashMap<>();

    private record Lock(String username, int year, int number, Instant expiresAt) {
        boolean isActive(Instant now) {
            return expiresAt.isAfter(now);
        }
    }

    @Autowired
    public AuthenticNumberService(AuthenticDocumentTypeRepository documentTypeRepository,
                                  AuthenticNumberCounterRepository counterRepository,
                                  @Value("${app.storage.authentic-numbers-dir}") String authenticNumbersDir) {
        this(documentTypeRepository, counterRepository, authenticNumbersDir, Clock.systemDefaultZone());
    }

    AuthenticNumberService(AuthenticDocumentTypeRepository documentTypeRepository,
                           AuthenticNumberCounterRepository counterRepository, String authenticNumbersDir, Clock clock) {
        this.documentTypeRepository = documentTypeRepository;
        this.counterRepository = counterRepository;
        this.root = Path.of(authenticNumbersDir).toAbsolutePath().normalize();
        this.clock = clock;
    }

    // ---- Configurare > Autentice ----

    @Transactional(readOnly = true)
    public List<AuthenticDocumentType> listDocumentTypes() {
        return documentTypeRepository.findAllByOrderByNameAsc();
    }

    @Transactional
    public AuthenticDocumentType addDocumentType(String name) {
        String cleaned = validName(name);
        if (documentTypeRepository.existsByNameIgnoreCase(cleaned)) {
            throw new IllegalArgumentException("Există deja un tip de document cu acest nume.");
        }
        AuthenticDocumentType type = documentTypeRepository.save(new AuthenticDocumentType(cleaned));
        createFileIfMissing(currentYear(), cleaned);
        return type;
    }

    /** Also renames the current year's file; earlier years' files keep the name they were written under. */
    @Transactional
    public void renameDocumentType(Long id, String name) {
        AuthenticDocumentType type = documentTypeRepository.findById(id).orElseThrow(NoSuchElementException::new);
        String cleaned = validName(name);
        if (documentTypeRepository.existsByNameIgnoreCaseAndIdNot(cleaned, id)) {
            throw new IllegalArgumentException("Există deja un tip de document cu acest nume.");
        }
        Path oldFile = fileOf(currentYear(), type.getName());
        Path newFile = fileOf(currentYear(), cleaned);
        type.setName(cleaned);
        documentTypeRepository.flush();
        if (Files.exists(oldFile) && !oldFile.equals(newFile)) {
            try {
                Files.move(oldFile, newFile);
            } catch (IOException e) {
                throw new UncheckedIOException("Could not rename " + oldFile, e);
            }
        }
    }

    /**
     * Refused once the type has a number reserved this year: re-adding it would restart its counter at 1
     * and hand out the same numbers again.
     */
    @Transactional
    public void deleteDocumentType(Long id) {
        AuthenticDocumentType type = documentTypeRepository.findById(id).orElseThrow(NoSuchElementException::new);
        if (nextNumber(id, currentYear()) > 1) {
            throw new IllegalArgumentException(
                    "Tipul \"" + type.getName() + "\" are numere rezervate în acest an și nu poate fi șters.");
        }
        documentTypeRepository.delete(type);
        locks.remove(id);
        Path file = fileOf(currentYear(), type.getName());
        try {
            if (Files.exists(file) && Files.size(file) == 0) {
                Files.delete(file);
            }
        } catch (IOException e) {
            log.warn("Could not remove the empty file {}: {}", file, e.getMessage());
        }
    }

    // ---- Utilitare > Număr autentic ----

    @Transactional(readOnly = true)
    public List<AuthenticNumberRowView> listRows(String username) {
        int year = currentYear();
        Map<Long, Integer> nextNumbers = new HashMap<>();
        counterRepository.findAllByYear(year)
                .forEach(counter -> nextNumbers.put(counter.getDocumentType().getId(), counter.getNextNumber()));
        Instant now = clock.instant();
        return documentTypeRepository.findAllByOrderByNameAsc().stream()
                .map(type -> {
                    Lock lock = locks.get(type.getId());
                    String lockedBy = lock != null && lock.isActive(now) && !lock.username().equals(username)
                            ? lock.username() : null;
                    return new AuthenticNumberRowView(type.getId(), type.getName(),
                            nextNumbers.getOrDefault(type.getId(), 1), lockedBy);
                })
                .toList();
    }

    /**
     * Holds the type's next number for {@code username} for {@link #LOCK_TIMEOUT} (pressing Rezervă again
     * renews it).
     *
     * @throws IllegalStateException while another user holds it
     */
    @Transactional(readOnly = true)
    public AuthenticNumberReservationView lock(Long documentTypeId, String username) {
        AuthenticDocumentType type = documentTypeRepository.findById(documentTypeId)
                .orElseThrow(NoSuchElementException::new);
        int year = currentYear();
        int number = nextNumber(documentTypeId, year);
        Instant now = clock.instant();
        Lock candidate = new Lock(username, year, number, now.plus(LOCK_TIMEOUT));
        Lock held = locks.compute(documentTypeId, (id, existing) ->
                existing != null && existing.isActive(now) && !existing.username().equals(username) ? existing : candidate);
        if (held != candidate) {
            throw new IllegalStateException("Un număr pentru \"" + type.getName() + "\" este în curs de rezervare de către "
                    + held.username() + ". Încercați din nou după ce termină.");
        }
        return new AuthenticNumberReservationView(documentTypeId, type.getName(), number, today());
    }

    /** The pop-up to show {@code username}: present only while they hold the type's lock. */
    @Transactional(readOnly = true)
    public Optional<AuthenticNumberReservationView> findOwnReservation(Long documentTypeId, String username) {
        Lock lock = locks.get(documentTypeId);
        if (lock == null || !lock.username().equals(username) || !lock.isActive(clock.instant())) {
            return Optional.empty();
        }
        return documentTypeRepository.findById(documentTypeId)
                .map(type -> new AuthenticNumberReservationView(documentTypeId, type.getName(), lock.number(), today()));
    }

    public void release(Long documentTypeId, String username) {
        locks.computeIfPresent(documentTypeId, (id, lock) -> lock.username().equals(username) ? null : lock);
    }

    /**
     * Completes {@code username}'s reservation: appends the line to the year's file, then moves the counter
     * on. A lock that ran out still counts as long as nobody else took the type in the meantime.
     *
     * @return the reserved number
     * @throws IllegalStateException if the user no longer holds the type, or the number changed (new year)
     */
    @Transactional
    public int reserve(Long documentTypeId, String username, String clientName, String cnp) {
        Lock lock = locks.get(documentTypeId);
        // Removing it claims it atomically, so a double submit can't reserve twice.
        if (lock == null || !lock.username().equals(username) || !locks.remove(documentTypeId, lock)) {
            throw new IllegalStateException("Rezervarea a expirat sau a fost preluată de alt utilizator. Apăsați din nou Rezervă.");
        }
        AuthenticDocumentType type = documentTypeRepository.findById(documentTypeId)
                .orElseThrow(NoSuchElementException::new);
        LocalDate today = today();
        AuthenticNumberCounter counter = counterRepository.findByDocumentTypeIdAndYear(documentTypeId, today.getYear())
                .orElseGet(() -> new AuthenticNumberCounter(type, today.getYear()));
        if (lock.year() != today.getYear() || counter.getNextNumber() != lock.number()) {
            throw new IllegalStateException("Numărul " + lock.number() + " pentru \"" + type.getName()
                    + "\" nu mai este disponibil. Apăsați din nou Rezervă.");
        }
        try {
            counter.increment();
            // Flushed first: if writing the file then fails, the counter rolls back with the transaction.
            counterRepository.saveAndFlush(counter);
            String line = "%d | %s | %s | %s | rezervat de: %s".formatted(
                    lock.number(), today.format(LINE_DATE), clientName.strip(), cnp.strip(), username);
            Files.createDirectories(yearDir(today.getYear()));
            Files.writeString(fileOf(today.getYear(), type.getName()), line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            locks.putIfAbsent(documentTypeId, lock);
            throw new UncheckedIOException("Could not write the authentic number file for " + type.getName(), e);
        }
        log.info("Authentic number {} reserved for document type {} by {}", lock.number(), type.getName(), username);
        return lock.number();
    }

    // ---- year folder ----

    /** Midnight on January 1st: the new year's folder, with an empty file per type. */
    @Scheduled(cron = "0 0 0 1 1 *")
    public void startNewYear() {
        createYearFiles(currentYear());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void createCurrentYearFilesOnStartup() {
        createYearFiles(currentYear());
    }

    void createYearFiles(int year) {
        log.info("Creating the authentic number files for {}", year);
        for (AuthenticDocumentType type : documentTypeRepository.findAllByOrderByNameAsc()) {
            try {
                createFileIfMissing(year, type.getName());
            } catch (UncheckedIOException e) {
                // Not fatal: the first reservation of the year creates the file anyway.
                log.warn("Could not create the {} file for {}: {}", year, type.getName(), e.getMessage());
            }
        }
    }

    // ---- helpers ----

    private int nextNumber(Long documentTypeId, int year) {
        return counterRepository.findByDocumentTypeIdAndYear(documentTypeId, year)
                .map(AuthenticNumberCounter::getNextNumber)
                .orElse(1);
    }

    private static String validName(String name) {
        String cleaned = name == null ? "" : name.strip();
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("Numele tipului de document este obligatoriu.");
        }
        if (cleaned.length() > 100) {
            throw new IllegalArgumentException("Numele poate avea cel mult 100 de caractere.");
        }
        if (INVALID_FILE_NAME_CHARS.matcher(cleaned).find() || cleaned.endsWith(".")) {
            throw new IllegalArgumentException(
                    "Numele nu poate conține caracterele < > : \" / \\ | ? * și nu se poate termina cu punct.");
        }
        return cleaned;
    }

    private Path yearDir(int year) {
        return root.resolve(String.valueOf(year));
    }

    Path fileOf(int year, String documentTypeName) {
        Path file = yearDir(year).resolve(documentTypeName + ".txt").normalize();
        if (!file.startsWith(root)) {
            throw new SecurityException("Authentic number file escapes its folder: " + documentTypeName);
        }
        return file;
    }

    private void createFileIfMissing(int year, String documentTypeName) {
        Path file = fileOf(year, documentTypeName);
        try {
            Files.createDirectories(yearDir(year));
            if (!Files.exists(file)) {
                Files.createFile(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create " + file, e);
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private int currentYear() {
        return today().getYear();
    }
}
