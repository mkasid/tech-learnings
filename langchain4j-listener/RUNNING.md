# langchain4j-listener: a meter, not a diary

A small Java program that attaches a `ChatModelListener` to a LangChain4j chat model and records, for every call: model, duration, token counts, finish reason, and error type. It never reads or stores the prompt or the reply.

It calls a real Gemini model (`gemini-3.5-flash-lite` by default, free tier). A Gemini API key in the `GEMINI_API_KEY` environment variable is required.

Requirements: Java 17 or newer, Maven.

```
export GEMINI_API_KEY=your-key
mvn -q compile exec:java
```

Optional: `GEMINI_CHAT_MODEL` to pick another model id. LangChain4j version: 1.26.0 (the OkHttp HTTP client artifact is 1.26.0-beta36, the version Maven Central lists for it).

`run-output.txt` is the real output of one run.
