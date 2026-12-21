package com.brinza.notary.workflow;

import com.brinza.notary.domain.AuthenticDocumentType;
import com.brinza.notary.repository.AuthenticDocumentTypeRepository;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "notar", roles = "ADMIN")
class AuthenticNumberWorkflowTest {

    private static final String CNP = "1800101221144";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AuthenticDocumentTypeRepository documentTypeRepository;
    @Value("${app.storage.authentic-numbers-dir}")
    private String authenticNumbersDir;

    @BeforeEach
    void cleanFiles() throws IOException {
        FileSystemUtils.deleteRecursively(Path.of(authenticNumbersDir));
    }

    private Long addTypeThroughConfigurare(String name) throws Exception {
        mockMvc.perform(post("/admin/settings/authentic-numbers").with(csrf()).param("name", name))
                .andExpect(redirectedUrl("/admin/settings/authentic-numbers"))
                .andExpect(flash().attribute("success", "Tipul de document a fost adăugat."));
        return documentTypeRepository.findAll().stream()
                .filter(type -> type.getName().equals(name))
                .map(AuthenticDocumentType::getId)
                .findFirst().orElseThrow();
    }

    private Path yearFile(String name) {
        return Path.of(authenticNumbersDir).resolve(String.valueOf(LocalDate.now().getYear())).resolve(name + ".txt");
    }

    @Test
    void typesConfiguredInConfigurareAreListedInUtilitare() throws Exception {
        addTypeThroughConfigurare("Procură");

        mockMvc.perform(get("/admin/settings/authentic-numbers"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString(">Autentice</a>")))
                .andExpect(content().string(Matchers.containsString("value=\"Procură\"")));
        mockMvc.perform(get("/admin/utilities/authentic-numbers"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString(">Număr autentic</a>")))
                .andExpect(content().string(Matchers.containsString("Tipul documentului")))
                .andExpect(content().string(Matchers.containsString("Următorul număr")))
                .andExpect(content().string(Matchers.containsString("<td>Procură</td>")));
        assertThat(Files.exists(yearFile("Procură"))).isTrue();
    }

    @Test
    void reservingANumberShowsThePopUpThenSavesTheLineAndMovesTheCounterOn() throws Exception {
        Long id = addTypeThroughConfigurare("Procură");

        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/lock", id).with(csrf()))
                .andExpect(redirectedUrl("/admin/utilities/authentic-numbers?reserve=" + id));
        mockMvc.perform(get("/admin/utilities/authentic-numbers").param("reserve", id.toString()))
                .andExpect(content().string(Matchers.containsString("id=\"reservationModal\"")))
                .andExpect(content().string(Matchers.containsString("id=\"reservationNumber\">1</dd>")))
                .andExpect(content().string(Matchers.containsString(
                        LocalDate.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy")))));

        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/reserve", id).with(csrf())
                        .param("clientName", "Ion Popescu").param("cnp", CNP))
                .andExpect(redirectedUrl("/admin/utilities/authentic-numbers"))
                .andExpect(flash().attribute("success", "Numărul 1 a fost rezervat."));

        assertThat(Files.readAllLines(yearFile("Procură"), StandardCharsets.UTF_8)).containsExactly(
                "1 | " + LocalDate.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
                        + " | Ion Popescu | " + CNP + " | rezervat de: notar");
        mockMvc.perform(get("/admin/utilities/authentic-numbers"))
                .andExpect(content().string(Matchers.containsString("fw-semibold\">2</td>")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("id=\"reservationModal\""))));
    }

    @Test
    void incompleteOrInvalidDetailsReopenThePopUpWithErrors() throws Exception {
        Long id = addTypeThroughConfigurare("Procură");
        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/lock", id).with(csrf()));

        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/reserve", id).with(csrf())
                        .param("clientName", "").param("cnp", "1800101221145"))
                .andExpect(redirectedUrl("/admin/utilities/authentic-numbers?reserve=" + id))
                .andExpect(flash().attribute("reservationErrors", Matchers.containsInAnyOrder(
                        "Numele este obligatoriu.", "CNP-ul nu este valid (13 cifre, cu cifra de control corectă).")));

        assertThat(Files.readAllLines(yearFile("Procură"))).isEmpty();
        mockMvc.perform(get("/admin/utilities/authentic-numbers").param("reserve", id.toString()))
                .andExpect(content().string(Matchers.containsString("id=\"reservationNumber\">1</dd>")));
    }

    @Test
    void anotherUserIsBlockedUntilTheReservationIsCancelled() throws Exception {
        Long id = addTypeThroughConfigurare("Procură");
        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/lock", id).with(csrf()));

        mockMvc.perform(get("/admin/utilities/authentic-numbers").with(user("maria").roles("UTILIZATOR")))
                .andExpect(content().string(Matchers.containsString("În curs de rezervare de către notar")));
        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/lock", id).with(csrf())
                        .with(user("maria").roles("UTILIZATOR")))
                .andExpect(redirectedUrl("/admin/utilities/authentic-numbers"))
                .andExpect(flash().attribute("error", Matchers.containsString("notar")));

        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/release", id).with(csrf()))
                .andExpect(redirectedUrl("/admin/utilities/authentic-numbers"));

        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/lock", id).with(csrf())
                        .with(user("maria").roles("UTILIZATOR")))
                .andExpect(redirectedUrl("/admin/utilities/authentic-numbers?reserve=" + id));
        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/reserve", id).with(csrf())
                        .with(user("maria").roles("UTILIZATOR"))
                        .param("clientName", "Ana Pop").param("cnp", CNP))
                .andExpect(flash().attribute("success", "Numărul 1 a fost rezervat."));
    }

    @Test
    void configurareRejectsDuplicatesAndKeepsTypesInUse() throws Exception {
        Long id = addTypeThroughConfigurare("Procură");
        mockMvc.perform(post("/admin/settings/authentic-numbers").with(csrf()).param("name", "procură"))
                .andExpect(flash().attribute("error", "Există deja un tip de document cu acest nume."));

        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/lock", id).with(csrf()));
        mockMvc.perform(post("/admin/utilities/authentic-numbers/{id}/reserve", id).with(csrf())
                .param("clientName", "Ion Popescu").param("cnp", CNP));

        mockMvc.perform(post("/admin/settings/authentic-numbers/{id}/delete", id).with(csrf()))
                .andExpect(flash().attribute("error", Matchers.containsString("nu poate fi șters")));
        mockMvc.perform(post("/admin/settings/authentic-numbers/{id}", id).with(csrf()).param("name", "Procură notarială"))
                .andExpect(flash().attribute("success", "Tipul de document a fost salvat."));
        assertThat(Files.readAllLines(yearFile("Procură notarială"))).hasSize(1);
    }

    @Test
    @WithMockUser(username = "maria", roles = "UTILIZATOR")
    void utilizatorReservesNumbersButCannotConfigureTypes() throws Exception {
        mockMvc.perform(get("/admin/utilities/authentic-numbers")).andExpect(status().isOk());
        mockMvc.perform(get("/admin/settings/authentic-numbers")).andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/settings/authentic-numbers").with(csrf()).param("name", "Procură"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "tehnic", roles = "TECHNICIAN")
    void technicianConfiguresTypesToo() throws Exception {
        mockMvc.perform(get("/admin/settings/authentic-numbers")).andExpect(status().isOk());
    }
}
