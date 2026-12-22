package com.dakprep.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "dakprep.ai")
public record AiProviderProperties(String provider) {
}
