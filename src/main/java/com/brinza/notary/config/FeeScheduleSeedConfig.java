package com.brinza.notary.config;

import com.brinza.notary.config.properties.FeeScheduleSeedProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource(value = "classpath:fee-schedule.yml", factory = YamlPropertySourceFactory.class)
@EnableConfigurationProperties(FeeScheduleSeedProperties.class)
public class FeeScheduleSeedConfig {
}
