package demo;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;

public class HandbookDemo {

    static final String VACATION_QUESTION = "How many vacation days do I get each year?";
    static final String SHARE_QUESTION = "What is the company's share price today?";
    static final double SIMILARITY_THRESHOLD = 0.75;

    public static void main(String[] args) {
        // A small FICTIONAL handbook, one Document per chunk, with metadata.
        List<Document> handbook = List.of(
                new Document("Full-time staff get 18 vacation days per calendar year. "
                        + "Unused vacation days do not carry over to the next year.",
                        java.util.Map.of("source", "handbook.md", "section", "Vacation")),
                new Document("Sick leave is paid for up to 10 days per year. "
                        + "Tell your manager before your shift starts.",
                        java.util.Map.of("source", "handbook.md", "section", "Sick leave")),
                new Document("Expense claims must be filed within 30 days, with the receipt attached.",
                        java.util.Map.of("source", "handbook.md", "section", "Expenses")),
                new Document("Password resets are done in the self-service portal. "
                        + "The help desk can unlock a locked account.",
                        java.util.Map.of("source", "handbook.md", "section", "Passwords")),
                new Document("The office is open from 8 AM to 6 PM, Monday to Friday.",
                        java.util.Map.of("source", "handbook.md", "section", "Office hours")));

        System.out.println("Chat model: " + GeminiModels.CHAT_MODEL
                + ", embedding model: " + GeminiModels.EMBEDDING_MODEL);
        EmbeddingModel embeddingModel = GeminiModels.embeddingModel();
        SimpleVectorStore vectorStore = SimpleVectorStore.builder(embeddingModel).build();
        vectorStore.add(handbook);   // embeds every chunk and stores chunk + vector

        PromptRecordingChatModel chatModel = new PromptRecordingChatModel(GeminiModels.chatModel());
        ChatClient chatClient = ChatClient.create(chatModel);

        // Step 0: look at the raw scores before choosing topK and the threshold.
        System.out.println("=== SCORES: every chunk, threshold 0.0 (accept all) ===");
        printScores(vectorStore, VACATION_QUESTION);
        printScores(vectorStore, SHARE_QUESTION);

        // Run A: closed book. No advisor, so the model only sees the question.
        System.out.println();
        System.out.println("=== RUN A: closed book (no advisor) ===");
        System.out.println("Q: " + VACATION_QUESTION);
        String closed = chatClient.prompt().user(VACATION_QUESTION).call().content();
        System.out.println("A: " + closed);

        // Run B: open book. QuestionAnswerAdvisor searches first, then calls the model.
        QuestionAnswerAdvisor rag = QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(SearchRequest.builder().topK(3).similarityThreshold(SIMILARITY_THRESHOLD).build())
                .build();

        System.out.println();
        System.out.println("=== RUN B: open book (QuestionAnswerAdvisor, topK 3, threshold " + SIMILARITY_THRESHOLD + ") ===");
        ask(chatClient, rag, chatModel, VACATION_QUESTION);

        // Run C: a question the handbook cannot answer, same advisor and threshold.
        System.out.println();
        System.out.println("=== RUN C: not in the handbook (same advisor) ===");
        ask(chatClient, rag, chatModel, SHARE_QUESTION);
    }

    static void ask(ChatClient chatClient, QuestionAnswerAdvisor rag,
                    PromptRecordingChatModel chatModel, String question) {
        System.out.println("Q: " + question);
        ChatClientResponse response = chatClient.prompt()
                .advisors(rag)
                .user(question)
                .call()
                .chatClientResponse();
        System.out.println("A: " + response.chatResponse().getResult().getOutput().getText());

        @SuppressWarnings("unchecked")
        List<Document> used = (List<Document>) response.chatResponse().getMetadata()
                .get(QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS);
        System.out.println("Retrieved documents: " + (used == null ? 0 : used.size()));
        if (used != null) {
            for (Document d : used) {
                System.out.printf("  score %.3f  %s / %s%n", d.getScore(),
                        d.getMetadata().get("source"), d.getMetadata().get("section"));
            }
        }
        System.out.println("--- prompt the model received ---");
        System.out.println(chatModel.lastPrompt().strip());
        System.out.println("---------------------------------");
    }

    static void printScores(SimpleVectorStore store, String question) {
        System.out.println("Q: " + question);
        List<Document> all = store.similaritySearch(SearchRequest.builder()
                .query(question).topK(5).similarityThreshold(SearchRequest.SIMILARITY_THRESHOLD_ACCEPT_ALL).build());
        for (Document d : all) {
            System.out.printf("  %.3f  %s%n", d.getScore(), d.getMetadata().get("section"));
        }
    }
}
