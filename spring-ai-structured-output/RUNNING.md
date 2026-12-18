# Spring AI structured output: triage a support ticket into a Java record

A small, runnable demo of `ChatClient ... .call().entity(TicketTriage.class, spec -> spec.validateSchema())`.

The model is a **scripted stub** (`ScriptedStubModel`): it returns canned replies in a fixed order, so the run is repeatable and needs no API key or network. It proves how Spring AI builds the schema, validates the reply, retries with the error, and converts the JSON into a record. It does not prove how well a real model fills the form.

Built and run with Spring AI 2.1.0 (`spring-ai-client-chat`), Java 21 (Temurin 21.0.5), Maven 3.9.9.

## Run

```
mvn -q compile exec:java
```

## What the four runs show
- **Run A**: `.content()` returns a paragraph; nothing typed to branch on.
- **Run B**: `.entity(TicketTriage.class, spec -> spec.validateSchema())`. The stub's first reply has `"priority": "high"` and no `summary`; Spring AI rejects it, appends the validation error to the prompt and calls again; the second reply is accepted. Prints the record, the call count and a routing decision.
- **Run C**: prints `new BeanOutputConverter<>(TicketTriage.class).getFormat()`, the instructions and JSON schema that go into the prompt.
- **Run D**: a schema-valid reply with `"priority": 99` passes the schema check; the demo's own range check (1 to 5) rejects it.

`run-output.txt` is the captured output of the real run (the three SLF4J lines at the top are a logging notice: no logger is on the classpath).
