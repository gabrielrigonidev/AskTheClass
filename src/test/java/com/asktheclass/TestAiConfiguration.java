package com.asktheclass;

import com.asktheclass.shared.AskTheClassProperties;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Model stubs for the {@code test} profile, where every Spring AI model is switched off:
 * automated tests never call OpenAI or Ollama.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestAiConfiguration {

	@Bean
	ScriptedChatModel chatModel() {
		return new ScriptedChatModel();
	}

	@Bean
	ScriptedTranscriptionModel transcriptionModel() {
		return new ScriptedTranscriptionModel();
	}

	@Bean
	EmbeddingModel embeddingModel(AskTheClassProperties properties) {
		return new WordHashingEmbeddingModel(properties.ai().embeddingDimensions());
	}

}
