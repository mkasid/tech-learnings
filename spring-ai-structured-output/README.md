# Make the Model Fill a Form: Structured Output in Spring AI

When a language model is called from Java, what usually comes back is prose. Prose is great for a person and awkward for code. If the next line of the program needs a category and a priority, it has to dig them out of a paragraph. Structured output in Spring AI fixes that: the answer is described as a Java record, and the reply comes back as an instance of that record.

## Where this is used

Anywhere a model's answer feeds the next step of a program instead of a person's eyes:

- sorting support tickets into queues
- pulling fields out of invoices, contracts and forms
- tagging product reviews or survey answers
- turning an email into a calendar entry or a task

In all of these, the model does the reading, and ordinary code does the routing, storing and counting. That only works if the code gets fields, not a paragraph.

## The use case: a support inbox that routes itself

Picture a support inbox that receives thousands of messages a day. Nobody wants a person to read every message just to decide where it goes. For every new ticket, the application has to:

1. Decide which team owns it: billing, outages, accounts, or other.
2. Decide how urgent it is, as a number the code can compare.
3. Write one short line an agent can read at a glance.
4. Add a few tags for search.

Here is the kind of ticket in the example:

> I was charged twice for my March invoice and now my card is over its limit. Please refund the duplicate charge today. Thanks, Priya

Asked plainly, a model answers with something like "This looks like a billing problem... I would treat it as fairly urgent." A person understands that at once. Routing code needs a team name and a number, and the paragraph gives it neither.

The usual workaround is to write "reply in JSON with these fields" in the prompt and parse the reply by hand. It works until it doesn't: the reply arrives wrapped in a markdown fence, a field is missing, or the priority says "high" instead of a number. Worse, the prompt text and the parsing code are two places that have to agree, and nothing keeps them in step except care.

Structured output turns this around. The record is the single source. Spring AI derives the schema, the format instructions and the parsing from the same type, so when a field changes, all three change together.


## How it works, in short

- **The record** is the blank form. Field names matter, because the model reads them. Where a name is not clear on its own, a description can be added with Jackson's `@JsonPropertyDescription`, and it ends up inside the schema.
- **`.entity(TicketTriage.class)`** ends the `ChatClient` call instead of `.content()`. Behind it, Spring AI creates a `BeanOutputConverter` for the type.
- **The JSON schema.** The converter generates a JSON schema from the record (JSON Schema draft 2020-12, per the reference docs) and format instructions: JSON only, no explanations, no markdown. In the default flow these are appended to the prompt as text. That is why it works with any chat model, and also why it is a request, not a guarantee.
- **Parsing.** The reply text is cleaned and read with Jackson into the record.
- **`validateSchema()`** checks the reply against the schema before conversion. If it fails, the validation error is appended to the prompt and the call is made again. The docs say the default is up to 3 repeat attempts, so at most 4 model calls, and token usage accumulates across attempts. It is powered by `StructuredOutputValidationAdvisor`.
- **`useProviderStructuredOutput()`** sends the schema to the provider as an API-level field instead of prompt text, where the provider supports it. It is off by default because support differs between providers and models. One concrete limit from the docs: OpenAI's structured outputs do not accept a top-level JSON array, so a `List<T>` with this switch fails there; wrap the list in a record.

## The tutorial

The demo is a plain Java program, no Spring Boot, built with Spring AI 2.1.0 (`spring-ai-client-chat`, resolved from Maven Central), Java 21 (Temurin 21.0.5) and Maven 3.9.9. The reference docs now name 2.1.1 as the latest stable release; the method names below were checked against the 2.1.0 jar used for the build.

One honest note before the steps: there is no real model in this demo. `ScriptedStubModel` is a stand-in that returns canned replies in a fixed order. That keeps the run repeatable and free, and it means the output proves how Spring AI builds the prompt, validates the reply, retries and converts it. It does not prove how well a real model fills the form. The stub's replies are scripted; Spring AI's reaction to them is not.

### Step 1: The build file

The only dependency is the chat client, managed by the Spring AI BOM:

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
```

### Step 2: Design the form as a record

```java
package demo;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** The "form" the model must fill in. Spring AI builds the JSON schema from this record. */
public record TicketTriage(
        @JsonPropertyDescription("Which team should handle the ticket")
        Category category,

        @JsonPropertyDescription("Urgency from 1 (low) to 5 (drop everything)")
        int priority,

        @JsonPropertyDescription("One plain sentence a support agent can read in two seconds")
        String summary,

        @JsonPropertyDescription("Short lowercase keywords")
        List<String> tags) {

    public enum Category { BILLING, OUTAGE, ACCOUNT, OTHER }
}
```

The enum limits `category` to four values. The descriptions are optional; they are there because "priority" alone does not tell the model which end of the scale is urgent. `snapshot-1.png` shows the record next to the `entity()` call from Step 5.

### Step 3: A stub model that shows what it received

```java
    @Override
    public ChatResponse call(Prompt prompt) {
        calls++;
        List<Message> messages = prompt.getInstructions();
        String last = messages.get(messages.size() - 1).getText();
        System.out.println("  [stub] call " + calls + ", prompt is " + last.length() + " characters");
        int note = last.indexOf("Output JSON validation failed because of:");
        if (note >= 0) {
            // Spring AI added the validation error to the prompt before calling again
            System.out.println("  [stub] prompt now contains: " + firstLine(last.substring(note), 220));
        }
        String reply = replies.isEmpty() ? "{}" : replies.poll();
        System.out.println("  [stub] replies: " + reply);
        return new ChatResponse(List.of(new Generation(new AssistantMessage(reply))));
    }
```

The stub prints the length of each prompt and, if Spring AI has added a validation error, the line that carries it.

### Step 4: Run A, ask for content

```java
        String letter = chatClient.prompt().user(TICKET).call().content();
```

The output:

```
=== RUN A: .content() returns a paragraph ===
  [stub] call 1, prompt is 135 characters
  [stub] replies: This looks like a billing problem. The customer was charged twice for one invoice and wants the duplicate refunded today, so I would treat it as fairly urgent.
Your code gets a String: This looks like a billing problem. The customer was charged twice for one invoice and wants the duplicate refunded today, so I would treat it as fairly urgent.
Typed fields to branch on: none
```

What to look for: a perfectly reasonable answer, and nothing code can switch on.

### Step 5: Run B, ask for the record with validateSchema()

The stub's first reply writes priority as the word "high" and leaves out the summary. The second reply has the right shape.

```java
        stub.script(
                // first reply: priority written as a word, summary missing
                "{\"category\": \"BILLING\", \"priority\": \"high\", \"tags\": [\"refund\"]}",
                // second reply: correct shape
                "{\"category\": \"BILLING\", \"priority\": 4, \"summary\": \"Customer was charged twice for the "
                        + "March invoice and wants the duplicate refunded.\", \"tags\": [\"refund\", \"duplicate-charge\"]}");
        TicketTriage triage = chatClient.prompt()
                .user("Triage this support ticket:\n" + TICKET)
                .call()
                .entity(TicketTriage.class, spec -> spec.validateSchema());
```

The output:

```
=== RUN B: .entity(TicketTriage.class) with validateSchema() ===
  [stub] call 1, prompt is 1323 characters
  [stub] replies: {"category": "BILLING", "priority": "high", "tags": ["refund"]}
  [stub] call 2, prompt is 1436 characters
  [stub] prompt now contains: Output JSON validation failed because of: string found, integer expected; required property 'summary' not found
  [stub] replies: {"category": "BILLING", "priority": 4, "summary": "Customer was charged twice for the March invoice and wants the duplicate refunded.", "tags": ["refund", "duplicate-charge"]}
Typed record: TicketTriage[category=BILLING, priority=4, summary=Customer was charged twice for the March invoice and wants the duplicate refunded., tags=[refund, duplicate-charge]]
Model calls: 2
Routing: billing-team (urgent, answer within the hour)
```

What to look for: the prompt grew from 1323 to 1436 characters between call 1 and call 2, because Spring AI appended the real validation error: "string found, integer expected; required property 'summary' not found". Only the second reply was converted. The routing line comes from a plain `switch` on the typed field:

```java
    static String route(TicketTriage t) {
        String queue = switch (t.category()) {
            case BILLING -> "billing-team";
            case OUTAGE -> "on-call-engineer";
            case ACCOUNT -> "account-desk";
            case OTHER -> "general-inbox";
        };
        return t.priority() >= 4 ? queue + " (urgent, answer within the hour)" : queue;
    }
```

The snapshots `snapshot-2.png` (Run A next to Run B) and `snapshot-3.png` (the rejected reply, the retry and the call count) show the same run.

### Step 6: Run C, print what goes into the prompt

```java
        String format = new BeanOutputConverter<>(TicketTriage.class).getFormat();
```

The first part of the output:

```
=== RUN C: what BeanOutputConverter adds to the prompt ===
Your response should be in JSON format.
Do not include any explanations, only provide a RFC8259 compliant JSON response following this format without deviation.
Do not include markdown code blocks in your response.
Remove the ```json markdown from the output.
Here is the JSON Schema instance your output must adhere to:
```{
  "$schema" : "https://json-schema.org/draft/2020-12/schema",
  "type" : "object",
  "properties" : {
    "category" : {
      "type" : "string",
      "enum" : [ "BILLING", "OUTAGE", "ACCOUNT", "OTHER" ],
      "description" : "Which team should handle the ticket"
    },
    "priority" : {
      "type" : "integer",
      "format" : "int32",
      "description" : "Urgency from 1 (low) to 5 (drop everything)"
    },
    "summary" : {
      "type" : "string",
```

What to look for: the instructions are plain text, the schema is draft 2020-12, the descriptions are inside it, and every field is required. This is exactly what the model is asked to follow (`snapshot-4.png`).

### Step 7: Run D, right shape, wrong value

```java
        stub.script("{\"category\": \"BILLING\", \"priority\": 99, \"summary\": \"Customer was charged twice "
                + "and wants a refund.\", \"tags\": [\"refund\"]}");
        TicketTriage odd = chatClient.prompt()
                .user("Triage this support ticket:\n" + TICKET)
                .call()
                .entity(TicketTriage.class, spec -> spec.validateSchema());
```

The output:

```
=== RUN D: schema-valid reply with priority 99 ===
  [stub] call 1, prompt is 1323 characters
  [stub] replies: {"category": "BILLING", "priority": 99, "summary": "Customer was charged twice and wants a refund.", "tags": ["refund"]}
Typed record: TicketTriage[category=BILLING, priority=99, summary=Customer was charged twice and wants a refund., tags=[refund]]
Model calls: 1 (the schema check passed)
Business check: REJECTED, priority 99 is outside 1 to 5. Sent to a person for review.
```

What to look for: the reply is schema-valid, so validation passes on the first call (`snapshot-5.png`). The check that caught it is plain application code:

```java
    static String check(TicketTriage t) {
        if (t.priority() < 1 || t.priority() > 5) {
            return "REJECTED, priority " + t.priority() + " is outside 1 to 5. Sent to a person for review.";
        }
        return "ok, routed to " + route(t);
    }
```


## Things to watch

- **Shape is not truth.** A priority of 99, or the wrong category, can be perfectly schema-valid. Range checks and business rules stay in your code, and how often the values are right is a job for evals.
- **The default flow is a request, not a guarantee.** The schema is prompt text. A model can still return prose or a missing field; `validateSchema()` exists for that, and it can run out of attempts.
- **Retries cost tokens.** Each attempt is a full call, and usage accumulates.
- **Provider support varies.** `useProviderStructuredOutput()` only helps where the provider and model support it, and the accepted schema features are often partial. It is not tested here: a stub has no provider.
- **No `entity()` on streaming.** The docs say `stream()` has no `entity()` method; parsing needs the whole reply.
- **Not tested in this demo:** a real model, the provider switch, and what happens when all retries fail. The demo also logs three SLF4J notice lines because no logger is on the classpath; they are harmless.

## Try it

Find one place where code digs a value out of a model's paragraph with string searches or a regex. Replace it with a small record and one `.entity(...)` call, switch on `validateSchema()`, and keep one plain check on the values that matter.
