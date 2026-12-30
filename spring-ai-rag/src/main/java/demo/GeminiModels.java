package demo;

import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingModel;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;

import com.google.genai.Client;

/** Builds the Gemini chat and embedding models from GEMINI_API_KEY (and optional model names). */
public final class GeminiModels {

    static final String CHAT_MODEL = env("GEMINI_CHAT_MODEL", "gemini-3.5-flash-lite");
    static final String EMBEDDING_MODEL = env("GEMINI_EMBEDDING_MODEL", "gemini-embedding-2");

    private GeminiModels() {
    }

    static GoogleGenAiChatModel chatModel() {
        Client client = Client.builder().apiKey(apiKey()).build();
        GoogleGenAiChatOptions options = GoogleGenAiChatOptions.builder()
                .model(CHAT_MODEL)
                .temperature(0.0)
                .build();
        return GoogleGenAiChatModel.builder().genAiClient(client).options(options).build();
    }

    static GoogleGenAiTextEmbeddingModel embeddingModel() {
        GoogleGenAiEmbeddingConnectionDetails connection = GoogleGenAiEmbeddingConnectionDetails.builder()
                .apiKey(apiKey())
                .build();
        GoogleGenAiTextEmbeddingOptions options = GoogleGenAiTextEmbeddingOptions.builder()
                .model(EMBEDDING_MODEL)
                .build();
        return new GoogleGenAiTextEmbeddingModel(connection, options);
    }

    private static String apiKey() {
        String key = System.getenv("GEMINI_API_KEY");
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("Set the GEMINI_API_KEY environment variable first.");
        }
        return key;
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
