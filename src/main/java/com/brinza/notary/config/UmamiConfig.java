package com.brinza.notary.config;

import com.brinza.notary.config.properties.UmamiSettings;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(UmamiSettings.class)
public class UmamiConfig {
}
