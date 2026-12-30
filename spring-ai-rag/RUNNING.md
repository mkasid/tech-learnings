# Spring AI RAG: answer from a handbook with QuestionAnswerAdvisor

A small, runnable demo of retrieval augmented generation with Spring AI's `QuestionAnswerAdvisor` over a `SimpleVectorStore`.

Both models are **real Google Gemini models**, called through Spring AI's Google GenAI modules:
- `GoogleGenAiTextEmbeddingModel` (default `gemini-embedding-2`) turns each chunk and each question into a vector, so paraphrases match by meaning.
- `GoogleGenAiChatModel` (default `gemini-3.5-flash-lite`, temperature 0) writes the answer. `PromptRecordingChatModel` wraps it only to print the exact prompt the model received.

Answers can vary a little between runs even at temperature 0, and scores depend on the embedding model.

The handbook in `HandbookDemo` is **fictional**, written for the demo, one `Document` per chunk with `source` and `section` metadata. A real load path reads and splits files with `TextReader` and `TokenTextSplitter`.

Built and run with Spring AI 2.1.1 (`spring-ai-client-chat`, `spring-ai-vector-store`, `spring-ai-vector-store-advisor`, `spring-ai-google-genai`, `spring-ai-google-genai-embedding`), Java 21 (Temurin 21.0.5), Maven 3.9.9.

## Run

Get a Gemini API key from Google AI Studio, then:

```
export GEMINI_API_KEY=your-key
mvn -q compile exec:java
```

Optional: `GEMINI_CHAT_MODEL` and `GEMINI_EMBEDDING_MODEL` pick other models.

## What the output shows
- **Scores first**: every chunk scored against both questions with threshold 0.0 (accept all). The vacation question scores 0.807 on the vacation chunk, but unrelated chunks still score 0.548 to 0.687; the share price question scores at most 0.550. Real embeddings put all workplace text fairly close, so the threshold is set from the gap: 0.75.
- **Threshold check**: `run-output-threshold-0.6.txt` is an earlier real run with threshold 0.6, where three chunks (0.807, 0.687, 0.627) entered the vacation prompt. That run is why the demo uses 0.75.
- **Run A, closed book**: no advisor; Gemini has no handbook, says it does not know the company, and suggests where to look.
- **Run B, open book**: `QuestionAnswerAdvisor` retrieves one chunk (score 0.807, handbook.md / Vacation), Gemini answers with the handbook's 18 days, and the printed prompt shows the chunk inside the advisor's default template.
- **Run C, not in the handbook**: no chunk reaches 0.75, the retrieved list is empty, and Gemini says it can't answer instead of guessing.

`run-output.txt` is the captured output of the real run (the three SLF4J lines at the top are a logging notice: no logger is on the classpath). Answer wording can vary slightly between runs.
