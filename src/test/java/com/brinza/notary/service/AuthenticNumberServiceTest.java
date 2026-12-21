package com.brinza.notary.service;

import com.brinza.notary.domain.AuthenticDocumentType;
import com.brinza.notary.dto.AuthenticNumberReservationView;
import com.brinza.notary.dto.AuthenticNumberRowView;
import com.brinza.notary.repository.AuthenticDocumentTypeRepository;
import com.brinza.notary.repository.AuthenticNumberCounterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class AuthenticNumberServiceTest {

    private static final String CNP = "1800101221144";

    @Autowired
    private AuthenticDocumentTypeRepository documentTypeRepository;
    @Autowired
    private AuthenticNumberCounterRepository counterRepository;
    @TempDir
    Path root;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-21T10:00:00Z"));
    private AuthenticNumberService service;

    @BeforeEach
    void setUp() {
        service = new AuthenticNumberService(documentTypeRepository, counterRepository, root.toString(), clock);
    }

    private Long addType(String name) {
        return service.addDocumentType(name).getId();
    }

    private List<String> lines(int year, String type) throws IOException {
        return Files.readAllLines(root.resolve(String.valueOf(year)).resolve(type + ".txt"), StandardCharsets.UTF_8);
    }

    private int nextNumber(Long typeId) {
        return service.listRows("admin").stream()
                .filter(row -> row.documentTypeId().equals(typeId))
                .findFirst().orElseThrow().nextNumber();
    }

    @Test
    void addingATypeCreatesItsEmptyFileInTheCurrentYearFolder() throws IOException {
        addType("Procură");

        assertThat(lines(2026, "Procură")).isEmpty();
    }

    @Test
    void countersStartAtOneAndAreIndependentPerType() {
        Long procura = addType("Procură");
        Long testament = addType("Testament");

        service.lock(procura, "admin");
        service.reserve(procura, "admin", "Ion Popescu", CNP);

        assertThat(nextNumber(procura)).isEqualTo(2);
        assertThat(nextNumber(testament)).isEqualTo(1);
    }

    @Test
    void reservationIsAppendedAsOneLinePerNumber() throws IOException {
        Long procura = addType("Procură");

        AuthenticNumberReservationView view = service.lock(procura, "admin");
        assertThat(view.number()).isEqualTo(1);
        assertThat(view.documentTypeName()).isEqualTo("Procură");
        assertThat(service.reserve(procura, "admin", "  Ion Popescu ", CNP)).isEqualTo(1);
        service.lock(procura, "maria");
        assertThat(service.reserve(procura, "maria", "Ana Pop", "2851231123454")).isEqualTo(2);

        assertThat(lines(2026, "Procură")).containsExactly(
                "1 | 21-12-2026 | Ion Popescu | 1800101221144 | rezervat de: admin",
                "2 | 21-12-2026 | Ana Pop | 2851231123454 | rezervat de: maria");
    }

    @Test
    void anotherUserCannotLockWhileTheTypeIsBeingReserved() {
        Long procura = addType("Procură");
        service.lock(procura, "admin");

        assertThatThrownBy(() -> service.lock(procura, "maria"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("admin");
        assertThat(service.listRows("maria")).extracting(AuthenticNumberRowView::lockedBy).containsExactly("admin");
        assertThat(service.listRows("admin")).extracting(AuthenticNumberRowView::lockedBy).containsOnlyNulls();
    }

    @Test
    void cancellingReleasesTheLockWithoutUsingTheNumber() {
        Long procura = addType("Procură");
        service.lock(procura, "admin");

        service.release(procura, "admin");

        assertThat(service.lock(procura, "maria").number()).isEqualTo(1);
    }

    @Test
    void anotherUserCannotReleaseOrCompleteSomeoneElsesLock() {
        Long procura = addType("Procură");
        service.lock(procura, "admin");

        service.release(procura, "maria");
        assertThatThrownBy(() -> service.reserve(procura, "maria", "Ana Pop", CNP))
                .isInstanceOf(IllegalStateException.class);
        assertThat(service.findOwnReservation(procura, "admin")).isPresent();
        assertThat(service.findOwnReservation(procura, "maria")).isEmpty();
    }

    @Test
    void anAbandonedLockExpiresAfterFiveMinutes() {
        Long procura = addType("Procură");
        service.lock(procura, "admin");

        clock.advance(Duration.ofMinutes(4));
        assertThatThrownBy(() -> service.lock(procura, "maria")).isInstanceOf(IllegalStateException.class);

        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        assertThat(service.findOwnReservation(procura, "admin")).isEmpty();
        assertThat(service.lock(procura, "maria").number()).isEqualTo(1);
        assertThatThrownBy(() -> service.reserve(procura, "admin", "Ion Popescu", CNP))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aReservationCanOnlyBeCompletedOnce() {
        Long procura = addType("Procură");
        service.lock(procura, "admin");
        service.reserve(procura, "admin", "Ion Popescu", CNP);

        assertThatThrownBy(() -> service.reserve(procura, "admin", "Ion Popescu", CNP))
                .isInstanceOf(IllegalStateException.class);
        assertThat(nextNumber(procura)).isEqualTo(2);
    }

    @Test
    void newYearStartsAgainAtOneInItsOwnFolder() throws IOException {
        Long procura = addType("Procură");
        service.lock(procura, "admin");
        service.reserve(procura, "admin", "Ion Popescu", CNP);
        service.lock(procura, "admin");
        service.reserve(procura, "admin", "Ana Pop", CNP);

        clock.set(Instant.parse("2027-01-01T00:00:00Z"));
        service.startNewYear();

        assertThat(lines(2027, "Procură")).isEmpty();
        assertThat(nextNumber(procura)).isEqualTo(1);
        service.lock(procura, "admin");
        service.reserve(procura, "admin", "Maria Ionescu", CNP);
        assertThat(lines(2027, "Procură")).containsExactly(
                "1 | 01-01-2027 | Maria Ionescu | 1800101221144 | rezervat de: admin");
        assertThat(lines(2026, "Procură")).hasSize(2);
    }

    @Test
    void aNumberLockedBeforeMidnightIsRefusedAfterTheYearChanges() {
        Long procura = addType("Procură");
        clock.set(Instant.parse("2026-12-31T23:58:00Z"));
        service.lock(procura, "admin");
        service.reserve(procura, "admin", "Ion Popescu", CNP);
        service.lock(procura, "admin");

        clock.set(Instant.parse("2027-01-01T00:01:00Z"));

        assertThatThrownBy(() -> service.reserve(procura, "admin", "Ana Pop", CNP))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nu mai este disponibil");
        assertThat(service.lock(procura, "admin").number()).isEqualTo(1);
    }

    @Test
    void typeNamesMustBeUniqueAndUsableAsFileNames() {
        addType("Procură");

        assertThatThrownBy(() -> addType("procură")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> addType("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> addType("../secret")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> addType("A|B")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> addType("Act.")).isInstanceOf(IllegalArgumentException.class);
        assertThat(documentTypeRepository.count()).isEqualTo(1);
    }

    @Test
    void renamingATypeRenamesItsCurrentYearFile() throws IOException {
        Long procura = addType("Procură");
        service.lock(procura, "admin");
        service.reserve(procura, "admin", "Ion Popescu", CNP);

        service.renameDocumentType(procura, "Procură specială");

        assertThat(Files.exists(root.resolve("2026").resolve("Procură.txt"))).isFalse();
        assertThat(lines(2026, "Procură specială")).hasSize(1);
        assertThat(documentTypeRepository.findById(procura)).map(AuthenticDocumentType::getName).contains("Procură specială");
    }

    @Test
    void aTypeWithReservationsThisYearCannotBeDeleted() {
        Long procura = addType("Procură");
        Long testament = addType("Testament");
        service.lock(procura, "admin");
        service.reserve(procura, "admin", "Ion Popescu", CNP);

        assertThatThrownBy(() -> service.deleteDocumentType(procura)).isInstanceOf(IllegalArgumentException.class);
        service.deleteDocumentType(testament);

        assertThat(documentTypeRepository.findAll()).extracting(AuthenticDocumentType::getName).containsExactly("Procură");
        assertThat(Files.exists(root.resolve("2026").resolve("Testament.txt"))).isFalse();
    }

    @Test
    void startupCreatesTheCurrentYearFolderWithAFilePerType() throws IOException {
        addType("Procură");
        addType("Testament");
        Files.delete(root.resolve("2026").resolve("Procură.txt"));

        service.createCurrentYearFilesOnStartup();

        assertThat(lines(2026, "Procură")).isEmpty();
        assertThat(lines(2026, "Testament")).isEmpty();
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void set(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
