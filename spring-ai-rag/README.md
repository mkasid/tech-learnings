# An Open Book for the Model: RAG with Spring AI's QuestionAnswerAdvisor

A language model was trained on public text. It has never seen a company's staff handbook, and it does not know that. Ask it how many vacation days the handbook allows and it can still produce a smooth, believable number. Retrieval augmented generation (RAG) changes the order of work: the application searches its own documents first, puts the passages that answer the question in front of the model, and only then asks for an answer. The model still writes the sentence. The facts come from the documents.

This tutorial builds that flow in Java with Spring AI 2.1.1, runs it, and reads the real output.

## Where this is used

RAG sits behind any assistant that must answer from an organisation's own material rather than from general knowledge:

- HR and policy assistants that answer questions about leave, expenses and benefits.
- IT help desks that answer from runbooks and how-to pages.
- Support bots that read product manuals and release notes.
- Internal search over a team's wiki, design documents or tickets.
- Compliance and legal lookups, where the answer must point at a clause.

## The use case: a staff handbook assistant

A company has a staff handbook with sections on vacation, sick leave, expense claims, password resets and office hours. Staff ask an assistant about it all day.

Here a confident wrong number is worse than no answer. An employee told the wrong vacation allowance plans a trip around a policy that does not exist, and finds out when the request is refused. So the application has to do four things:

1. **Find the right part of the handbook for each question**, even when the question uses different words from the page.
2. **Give that text to the model**, so the answer comes from the handbook and not from a guess.
3. **Show which page the answer came from**, so it can be logged, cited and checked.
4. **Say plainly when the handbook does not cover the question**, instead of inventing something.

Doing this by hand means pasting handbook sections into prompts and choosing which ones each time. Pasting the whole handbook into every prompt costs tokens and buries the answer in unrelated text. RAG does the choosing per question.

## How it works, in short

- **Chunks.** Documents are split into passages small enough to fit in a prompt and specific enough to match one question. Spring AI reads files with readers such as `TextReader` and splits them with splitters such as `TokenTextSplitter`. Too large, and every prompt carries noise and cost. Too small, and a passage loses the sentence that made it make sense.
- **Embeddings.** An `EmbeddingModel` turns each chunk into a vector, a list of numbers placed so that passages with similar meaning sit close together.
- **VectorStore.** `vectorStore.add(chunks)` embeds each chunk and stores the chunk with its vector and its metadata (source file, section and so on). `SimpleVectorStore` is an in-memory store meant for testing and demonstration; production uses a real store such as pgvector or Redis.
- **Search.** The same embedding model embeds the question, and the store returns the closest chunks. `SearchRequest` controls the result: `topK` caps how many chunks come back (default 4), and `similarityThreshold` drops weak matches (default 0.0, which accepts every match). A filter expression can also restrict results by metadata.
- **QuestionAnswerAdvisor.** An advisor on the `ChatClient`. Before the model call it runs the search and merges the retrieved chunks into the user text with a prompt template that has two placeholders, `query` and `question_answer_context`. The template can be replaced with `.promptTemplate(...)`.
- **Retrieved documents metadata.** The advisor puts the documents it used into the `ChatResponse` metadata under `QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS` (the key `"qa_retrieved_documents"`). That list is what an application logs, cites and evaluates.

Two things RAG does not do. It does not teach the model the documents: nothing is trained, and the passages are pasted into each prompt, at token cost, every time. And it does not stop every mistake: the model can still misread a chunk or blend two of them. The honest claim is grounded answers plus sources to check.

## Tutorial

The example is a plain Java program with Maven and no Spring Boot. **It calls real Google Gemini models** through Spring AI's Google GenAI modules: `gemini-embedding-2` turns text into vectors, and `gemini-3.5-flash-lite` writes the answers. It needs a Gemini API key from Google AI Studio and a network connection. The handbook is fictional, written for the example.

Because the models are real, two runs can word an answer a little differently, even with the temperature set to 0. The scores and the retrieved pages stay the same for the same text and the same embedding model.

### Step 1: the build file

Five Spring AI modules: the chat client, the vector store (for `SimpleVectorStore`), the vector store advisor (for `QuestionAnswerAdvisor`), and the two Google GenAI modules for the Gemini chat and embedding models. The BOM sets every version.

```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-bom</artifactId>
            <version>${spring-ai.version}</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>

<dependencies>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-client-chat</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-vector-store-advisor</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-vector-store</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-google-genai</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-google-genai-embedding</artifactId>
    </dependency>
</dependencies>
```

### Step 2: connect to Gemini

One small class builds both models. The API key is read from the `GEMINI_API_KEY` environment variable, so it never sits in the code. The model names can be changed with `GEMINI_CHAT_MODEL` and `GEMINI_EMBEDDING_MODEL`.

```java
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
```

### Step 3: see the prompt the model receives

To show what the advisor sends, the chat model is wrapped in a class that passes every call straight to Gemini and keeps a copy of the last message. It changes nothing about the call.

```java
@Override
public ChatResponse call(Prompt prompt) {
    List<Message> messages = prompt.getInstructions();
    lastPrompt = messages.get(messages.size() - 1).getText();
    return delegate.call(prompt);
}
```

### Step 4: a small fictional handbook in a SimpleVectorStore

Each chunk is a `Document` with `source` and `section` metadata. The chunks here are written by hand; a real load path reads a file with `TextReader` and splits it with `TokenTextSplitter` before `vectorStore.add(...)`. Adding the chunks sends each one to the embedding model once.

```java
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
```

Run it:

```
export GEMINI_API_KEY=your-key
mvn -q compile exec:java
```

### Step 5: print the scores before choosing any settings

Before wiring the advisor, the demo asks the store for every chunk with the threshold at 0.0, for both questions:

```java
static void printScores(SimpleVectorStore store, String question) {
    System.out.println("Q: " + question);
    List<Document> all = store.similaritySearch(SearchRequest.builder()
            .query(question).topK(5).similarityThreshold(SearchRequest.SIMILARITY_THRESHOLD_ACCEPT_ALL).build());
    for (Document d : all) {
        System.out.printf("  %.3f  %s%n", d.getScore(), d.getMetadata().get("section"));
    }
}
```

Real output:

```
=== SCORES: every chunk, threshold 0.0 (accept all) ===
Q: How many vacation days do I get each year?
  0.807  Vacation
  0.687  Sick leave
  0.627  Office hours
  0.617  Expenses
  0.548  Passwords
Q: What is the company's share price today?
  0.550  Office hours
  0.524  Expenses
  0.522  Sick leave
  0.519  Vacation
  0.480  Passwords
```

What to look for: the vacation chunk scores highest, 0.807. But unrelated chunks do not score near zero. Sick leave scores 0.687 for the vacation question, and the best match for the share price question, which the handbook cannot answer at all, still scores 0.550. A real embedding model places all workplace text fairly close together, so the useful signal is the gap between the right chunk and the rest, not the raw number.

That matters for the threshold. A first run with `similarityThreshold` 0.6 let three chunks into the vacation prompt:

```
=== RUN B: open book (QuestionAnswerAdvisor, topK 3, threshold 0.6) ===
Q: How many vacation days do I get each year?
A: Based on the provided context, full-time staff get 18 vacation days per calendar year.
Retrieved documents: 3
  score 0.807  handbook.md / Vacation
  score 0.687  handbook.md / Sick leave
  score 0.627  handbook.md / Office hours
```

The answer was still right, but two unrelated chunks were paid for in tokens and could confuse a harder question. From the printed scores, 0.75 sits above every unrelated chunk (0.687 at most) and below the right one (0.807), so the demo uses 0.75. With a larger handbook the same check has to be repeated on real questions; a threshold tuned on five chunks is a starting point, not a rule.

### Step 6: closed book

The same question with no advisor:

```
=== RUN A: closed book (no advisor) ===
Q: How many vacation days do I get each year?
A: I don't have access to your personal employment information, as I am an AI and don't know who you are or where you work. 

To find out how many vacation days you get, you can check:
* Your company's employee handbook or intranet.
* Your offer letter or employment contract.
* Your HR or personnel department.
* Your payroll or time-off tracking system (like Workday, ADP, Gusto, etc.).
```

What to look for: with only the question in front of it, the model does not know the company and says so, then suggests where to look. It did not invent a number this time, but it also could not help. Nothing in the call gave it the handbook.

### Step 7: open book with QuestionAnswerAdvisor

The advisor is built with the settings chosen in step 5 and added to the call. The retrieved documents are read from the response metadata.

```java
QuestionAnswerAdvisor rag = QuestionAnswerAdvisor.builder(vectorStore)
        .searchRequest(SearchRequest.builder().topK(3).similarityThreshold(SIMILARITY_THRESHOLD).build())
        .build();
```

```java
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
```

Real output:

```
=== RUN B: open book (QuestionAnswerAdvisor, topK 3, threshold 0.75) ===
Q: How many vacation days do I get each year?
A: Based on the provided context, full-time staff get 18 vacation days per calendar year.
Retrieved documents: 1
  score 0.807  handbook.md / Vacation
--- prompt the model received ---
How many vacation days do I get each year?

Context information is below, surrounded by ---------------------

---------------------
Full-time staff get 18 vacation days per calendar year. Unused vacation days do not carry over to the next year.
---------------------

Given the context and provided history information and not prior knowledge,
reply to the user comment. If the answer is not in the context, inform
the user that you can't answer the question.
---------------------------------
```

What to look for: one document came back, the vacation chunk with score 0.807 and its metadata (handbook.md / Vacation). Gemini's answer carries the handbook's 18 days. The printed prompt shows how the advisor's default template wraps the retrieved text between two dashed lines and adds the instruction to say it cannot answer when the answer is not in the context. See snapshot-2.png.

### Step 8: a question the handbook cannot answer

Same advisor, same threshold:

```
=== RUN C: not in the handbook (same advisor) ===
Q: What is the company's share price today?
A: I'm sorry, but I can't answer the question because the provided context does not contain any information about the company's share price.
Retrieved documents: 0
--- prompt the model received ---
What is the company's share price today?

Context information is below, surrounded by ---------------------

---------------------
---------------------

Given the context and provided history information and not prior knowledge,
reply to the user comment. If the answer is not in the context, inform
the user that you can't answer the question.
---------------------------------
```

What to look for: no chunk reached 0.75, so the retrieved list is empty. The advisor still sent the template, with an empty context block, and Gemini followed the instruction: it said it cannot answer instead of guessing a share price. See snapshot-3.png. With the default threshold of 0.0, all five unrelated chunks would have been placed in this prompt.


## Things to watch

- **Retrieval quality decides answer quality.** When an answer looks wrong, print the retrieved chunks and their scores before blaming the model. Wrong chunks in, wrong answer out.
- **The default threshold accepts everything.** `similarityThreshold` defaults to 0.0, so an off-topic question still gets context unless the threshold is set on purpose, from real scores.
- **Real scores are not near zero for unrelated text.** Set the threshold from the gap you see in printed scores, and check it again when the documents or the embedding model change.
- **topK costs tokens.** Every retrieved chunk is pasted into the prompt. A high topK adds near-misses, noise and cost.
- **Chunk size is a trade-off.** Large chunks carry noise; small chunks lose context.
- **SimpleVectorStore is for demos.** It lives in memory and its contents vanish on restart. A real store keeps the advisor code the same.
- **Grounding is not a guarantee.** The model can still misread or blend chunks. Log the retrieved documents and evaluate answers against them.
- **Keep the key out of the code.** Read it from the environment, as the example does, and never commit it.
- **The next rung.** `RetrievalAugmentationAdvisor` in the `spring-ai-rag` module splits the flow into modular steps: query rewriting or expansion, retrieval, joining, post-processing such as re-ranking, then augmentation. It was not built in this demo.
- **What was not tested here:** paraphrased questions beyond the two shown, metadata filter expressions, a large handbook, and a persistent vector store.

## Try it

Take ten real questions a team asks about one document. Run only the retrieval step, print the chunks and scores for each, and count how many find the right passage before any model is involved.
