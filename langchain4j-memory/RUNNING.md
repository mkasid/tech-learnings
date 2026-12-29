# langchain4j-memory

A small plain Java demo of chat memory in LangChain4j: one memory per customer with `@MemoryId` and a `chatMemoryProvider`, a `MessageWindowChatMemory` of 6 messages, and a printout of what is left in memory.

- No Spring Boot, no API key, no network calls.
- The model is a scripted stub (`ScriptedStubModel`): it has no fields and answers only from the messages inside each request, so anything it "remembers" was sent to it again by LangChain4j's chat memory.

## Run

Needs Java 17 or newer and Maven.

```
mvn -q compile exec:java
```

Tested with Java 21.0.5, Maven 3.9.9 and LangChain4j 1.25.1 (via `langchain4j-bom`). The output of that run is in `run-output.txt`.

SLF4J prints a "No SLF4J providers were found" warning on stderr because no logger is configured. It does not affect the demo.

## Files

- `pom.xml`: the BOM, the `langchain4j` core module, and the exec plugin with the main class.
- `src/main/java/demo/SupportAssistant.java`: the AI Service interface (system message, `@MemoryId`, `ChatMemoryAccess`).
- `src/main/java/demo/ScriptedStubModel.java`: the stateless stub model.
- `src/main/java/demo/MemoryDemo.java`: the wiring and the conversation (Alice and Bob interleaved, six more questions for Alice, the final memory printout).
- `run-output.txt`: the real output.
