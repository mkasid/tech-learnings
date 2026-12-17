# Tool calling with LangChain4j AI Services

A small plain Java demo: an AI Service with one `@Tool` method (`findBooking`) that looks up sample bookings.

## Run it

Needs Java 17 or newer and Maven. From this folder:

```
mvn -q compile exec:java
```

No API key and no network call to a model. Maven downloads `dev.langchain4j:langchain4j:1.25.0` on the first build.
SLF4J prints three "No SLF4J providers were found" warning lines at the start; they are harmless (no logger is configured) and are left out of the saved output files.

## What is in it

| File | What it does |
|---|---|
| `Assistant.java` | The AI Service interface: `String chat(String userMessage)` |
| `BookingTools.java` | The tool: `findBooking(bookingRef)`, validates the format, reads SAMPLE data, returns "No booking found ..." for unknown references |
| `ScriptedStubModel.java` | A scripted stand-in for a real chat model (see below) |
| `BookingDemo.java` | Wires `AiServices.builder(...).chatModel(...).tools(...)` and asks about BK-1042 and BK-9999 |
| `run-output.txt` | Output of the real run |
| `first-run-without-parameters-output.txt` | Output of the first run, before `maven.compiler.parameters` was set (the tool received `null`) |

## The stub model, plainly

`ScriptedStubModel` plays the model's part from a fixed script so the run is the same every time:
on the first call it asks for `findBooking` with the reference it finds in the question;
once a tool result is in the messages, it writes the answer from that result only.
It does not decide anything. A real model chooses the tool and the arguments itself, and can get them wrong.
To try a real model, replace `new ScriptedStubModel()` in `BookingDemo` with a chat model from a LangChain4j provider module that supports tools.

## Why `maven.compiler.parameters` is set

Without it, Java drops parameter names at compile time, LangChain4j names the tool parameter `arg0`,
the `{"bookingRef": ...}` argument matches nothing, and the method receives `null`.
Either compile with `-parameters` (done here in the pom) or give the name explicitly with `@P(name = "bookingRef", value = "...")`.

The bookings in `BookingTools` are sample data, not real records.
