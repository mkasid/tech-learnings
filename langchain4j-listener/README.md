# A Meter, Not a Diary: watching a LangChain4j chat model without logging what people say

These are my notes from working through today's learning. I am not an expert on this, so where I am unsure I say so. Everything below ran for real: the example calls a Gemini Flash-Lite model (`gemini-3.5-flash-lite`) on the free tier, with LangChain4j 1.26.0.

## Where this is used

Any team that puts a chat assistant in front of people ends up asking the same three questions. How long does each model call take? How much does each call use, since providers bill by usage? How often does a call fail? Support assistants, internal helpers and tutoring tools all need those answers.

## The use case

Picture a help assistant on a company website. Hundreds of people ask it questions every day, and each question is one call to an AI model. Without numbers, the first sign of trouble is a customer complaint: a slow afternoon, a bigger bill, a run of failed calls.

The easy fix is to log every question and every reply. The cost is that people type names, addresses and health worries into assistants, so those words now sit in log files that many people can open and that may be kept for years.

So the question for today: can we watch the assistant closely without keeping what people said?

Prefer to watch first? The same idea is explained in plain words in a short video: https://go.kasidwala.com/langchain4j-listener-video

## The idea: a meter, not a diary

An electricity meter records how many units a house used and when the use was high. It does not record what anyone inside was doing. A diary records the day in words. Full request logging is the diary. A small watcher that records the model, the time taken, the token counts and the failures is the meter.

## How it works in short

LangChain4j has an interface called `ChatModelListener`. You attach a listener when you build the chat model, and the library calls it at three moments for each request:

- `onRequest`, just before the request goes to the provider.
- `onResponse`, after a successful reply. Its context holds the response and its metadata, including `TokenUsage` (input, output and total token counts as the provider reports them).
- `onError`, when the call fails.

These are three separate calls, so a local variable cannot carry the start time from one to the next. Each context has an attributes map that lives for the whole request, so I store the start time there in `onRequest` and read it back later. The listener can see the prompt and the reply too. What it records is my choice, and here it records only model, duration, tokens, finish reason and error type.

## Tutorial

### 1. Set up

You need Java 17 or newer, Maven, and a Gemini API key in the `GEMINI_API_KEY` environment variable. The dependencies are `langchain4j` and `langchain4j-google-ai-gemini`, both at 1.26.0, which was the latest release on Maven Central when I built this. I also added the OkHttp HTTP client artifact (`langchain4j-http-client-okhttp`, version 1.26.0-beta36) because the default Java HTTP client failed to start on my Windows machine with a loopback error. On another machine the default client may work without it. That is a detail of my setup, not of the listener.

### 2. Write the listener

This is the whole class, copied from the run:

```java
package demo;

import dev.langchain4j.model.chat.listener.ChatModelErrorContext;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelRequestContext;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import dev.langchain4j.model.output.TokenUsage;

import java.util.ArrayList;
import java.util.List;

/** Records facts about each model call, never the prompt or the reply. */
public class MeterListener implements ChatModelListener {

    public record Call(String model, long millis, int inTokens,
                       int outTokens, String finishReason, String errorType) {}

    private static final String START = "meter.start";
    private final List<Call> calls = new ArrayList<>();
    private int requests = 0;

    @Override
    public void onRequest(ChatModelRequestContext ctx) {
        requests++;
        ctx.attributes().put(START, System.nanoTime());
    }

    @Override
    public void onResponse(ChatModelResponseContext ctx) {
        long ms = elapsedMillis(ctx.attributes().get(START));
        var meta = ctx.chatResponse().metadata();
        TokenUsage usage = meta.tokenUsage();
        int in = count(usage == null ? null : usage.inputTokenCount());
        int out = count(usage == null ? null : usage.outputTokenCount());
        calls.add(new Call(meta.modelName(), ms, in, out,
                String.valueOf(meta.finishReason()), null));
    }

    @Override
    public void onError(ChatModelErrorContext ctx) {
        long ms = elapsedMillis(ctx.attributes().get(START));
        String model = ctx.chatRequest().parameters().modelName();
        calls.add(new Call(model, ms, 0, 0, null,
                ctx.error().getClass().getSimpleName()));
    }

    private static int count(Integer n) { return n == null ? 0 : n; }

    private static long elapsedMillis(Object start) {
        return (System.nanoTime() - (Long) start) / 1_000_000;
    }

    public List<Call> calls() { return calls; }
    public int requests() { return requests; }
}
```

`onRequest` counts the request and stores the start time. `onResponse` reads it back, computes the duration and reads the token counts from the response metadata. `onError` does the same timing and keeps only the class name of the error. Nothing touches the prompt or the reply text. After you run it, look for that: no field in the record holds any text from the conversation.

### 3. Attach it to the model

```java
    static ChatModel build(String apiKey, String modelName, List<ChatModelListener> listeners) {
        return GoogleAiGeminiChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(0.0)
                .maxOutputTokens(120)
                .maxRetries(0)
                .listeners(listeners)
                .build();
    }
```

The `listeners(...)` call on the builder is the only link between the model and the watcher. I set `maxRetries(0)` so each call is counted once, and a small `maxOutputTokens` so replies stay short.

### 4. Make the calls

`Main.java` makes three short, different calls (a one-sentence summary, a short list, a one-line rewrite), then builds a second model with the name `not-a-real-model` and calls it, so one failure is counted on purpose. The program catches that failure and carries on. Run it with:

```
export GEMINI_API_KEY=your-key
mvn -q compile exec:java
```

### 5. Read the output

What the listener recorded:

```
Model: gemini-3.5-flash-lite   LangChain4j: 1.26.0

== What the listener recorded ==
call 1   2378 ms  in=22  out=21  finish=STOP
call 2   1035 ms  in=19  out=79  finish=STOP
call 3   1858 ms  in=15  out=13  finish=STOP
call 4    212 ms  error=ModelNotFoundException

== Summary ==
requests=4  successes=3  failures=1
input tokens=56  output tokens=113
slowest call: #1 (2378 ms)
```

Look at three things. Each successful call has a duration, input tokens, output tokens and a finish reason (`STOP`). The fourth call shows `ModelNotFoundException` and no tokens, because a failed call reported no usage. The summary counts four requests, three successes and one failure. The durations vary from run to run, so yours will differ.

The replies that the application showed to its user are printed in a separate block, and the record above contains none of them:

```
== Application output (what the user sees, not recorded) ==
  - An electricity meter records only the total energy consumed by a home, not the specific activities that used it.
  - Here are three things a team might track about a chat assistant:
    
    * **User satisfaction (CSAT):** Ratings or feedback scores left by users after interacting with the assistant.
    * **Intent recognition accuracy:** How often the assistant correctly understands what the user is asking.
    * **Escalation rate:** The percentage of conversations that need to be handed over to a human support agent.
  - "Could you please send me the report at your earliest convenience?"
```

`snapshot-1.png` shows the recorded block and summary, and `snapshot-2.png` shows the listener code.

https://github.com/mkasid/tech-learnings/tree/main/langchain4j-listener

## Things to watch

- Callbacks run on the same thread as the model call, so keep them quick. Record a number and hand slow work to something else.
- A listener observes. If it throws, the library logs a warning and the request carries on. It is not a guardrail.
- Retries do not call `onRequest` again, and `onError` is called once for a regular chat model. A failed or cancelled call may report no token usage even if the provider billed for it.
- One listener on the model sees every call made through it, including extra calls from a tool loop, so counts can exceed the number of user questions.
- The `langchain4j-micrometer-metrics` module has a ready-made listener (metrics `gen_ai.client.token.usage` and `gen_ai.client.operation.duration`). The docs mark it, and the naming it follows, as experimental, so names may change. I hand-wrote the listener so the mechanism is visible, and have not tried the module myself.
- Debugging one wrong answer may still need the words, under controlled access. The meter does not replace that.

## Source

LangChain4j observability guide: https://docs.langchain4j.dev/tutorials/observability/

## Try it

Take any assistant you run and list what you would record about each call. Then cross out anything that is a person's own words.
