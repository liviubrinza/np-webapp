package com.brinza.notary.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Each service card's title band on the public Services page has a light grey fill so
 * consecutive entries don't blend into their description/duration rows.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ServiceCardHeaderStyleTest {

    private static final Pattern VERSIONED_CSS = Pattern.compile("/css/style-([0-9a-f]{32})\\.css");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void servicesPageTitlesUseTheServiceCardHeader() throws Exception {
        mockMvc.perform(get("/ro/services"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("card-header service-card-header")));
    }

    @Test
    void serviceCardHeaderHasLightGreyFill() throws Exception {
        String html = mockMvc.perform(get("/ro/services")).andReturn().getResponse().getContentAsString();
        Matcher matcher = VERSIONED_CSS.matcher(html);
        assertThat(matcher.find()).as("versioned stylesheet link").isTrue();
        String css = mockMvc.perform(get(matcher.group()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(css).containsPattern(
                "\\.service-card-header \\{\\s*background-color: #efefef;");
    }
}
