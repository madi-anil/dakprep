package com.dakprep.ai;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AiProfileConfigTest {

    private final YamlPropertySourceLoader loader = new YamlPropertySourceLoader();

    @Test
    void geminiProfileSelectsGoogleGenAiChatModel() throws IOException {
        List<PropertySource<?>> sources = loader.load("gemini", new ClassPathResource("application-gemini.yml"));
        assertThat(sources).isNotEmpty();
        PropertySource<?> source = sources.getFirst();
        assertThat(source.getProperty("spring.ai.model.chat")).isEqualTo("google-genai");
        assertThat(source.getProperty("dakprep.ai.provider")).isEqualTo("gemini");
        assertThat(source.getProperty("spring.ai.google.genai.chat.options.temperature")).isEqualTo(0.2);
        assertThat(String.valueOf(source.getProperty("spring.ai.google.genai.chat.options.max-output-tokens"))).contains("2048");
        assertThat(source.getProperty("spring.ai.google.genai.chat.options.response-mime-type")).isEqualTo("application/json");
    }

    @Test
    void ollamaProfileSelectsOllamaChatModel() throws IOException {
        List<PropertySource<?>> sources = loader.load("ollama", new ClassPathResource("application-ollama.yml"));
        assertThat(sources).isNotEmpty();
        PropertySource<?> source = sources.getFirst();
        assertThat(source.getProperty("spring.ai.model.chat")).isEqualTo("ollama");
        assertThat(source.getProperty("dakprep.ai.provider")).isEqualTo("ollama");
        assertThat(source.getProperty("spring.ai.ollama.chat.options.temperature")).isEqualTo(0.2);
        assertThat(String.valueOf(source.getProperty("spring.ai.ollama.chat.options.num-predict"))).contains("2048");
        assertThat(source.getProperty("spring.ai.ollama.chat.options.format")).isEqualTo("json");
    }
}
