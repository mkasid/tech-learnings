# Spring AI advisors: a hands-on tutorial

## Where advisors are used

Spring AI is the library Java teams use to call AI models from Spring applications. Advisors are the part of Spring AI that runs around every call to the model. You find them in support chatbots, internal help desks, document search assistants, and any Java service that sends questions to a model in production. If your app does anything more than pass a question straight through, advisors are where that extra work lives.

## The use case: a bank support assistant

Take a bank's support assistant. A customer types "Why was my card declined?". To answer that well, the app has to do much more than forward the question:

1. **Say who the customer is.** The answer depends on the account: a gold card has different limits than a basic one.
2. **Include what was said before.** The model does not remember anything between calls. If the customer mentioned a trip abroad a minute ago, the app has to send that again.
3. **Add the bank's own rules.** The answer should come from the bank's card policy, not from the model's general knowledge.
4. **Keep a record.** A bank must be able to show what was asked and what was answered.
5. **Block some questions completely.** A question about a password should never reach the model.

Without advisors, a developer writes all of this by hand around every call. The chat screen does it one way, the email bot another, and sooner or later one place forgets the safety check. Nobody can say for sure what the model actually received.

Advisors move each of these jobs into its own small class. You register them once on the `ChatClient`, and every call goes through them. In the airport picture I use for this: the request is a traveller carrying a folder (the prompt), each advisor is a checkpoint desk, and the model is the flight at the end.

## How it works, in short

- For each call, `ChatClient` collects the advisors registered with `defaultAdvisors(...)` plus any added to that call with `advisors(...)`.
- It sorts them by `getOrder()`. The lowest number runs first on the way to the model and last on the way back, like a stack. Equal numbers run in an undefined order, so give every advisor its own number.
- An advisor can change the request before the model sees it (add context, history, documents), only watch (logging), or answer without calling the model (a guard or a cache).
- Spring adds two advisors for you: a `ToolCallingAdvisor` near the front, and the advisor that actually calls the model at the very end. An advisor ordered after the tool advisor runs again for every tool round.
- Built-in advisors include `SafeGuardAdvisor` and `SimpleLoggerAdvisor` (order 0), `QuestionAnswerAdvisor` and `RetrievalAugmentationAdvisor` for documents, and in 2.1 the session advisors for memory (`SessionTurnAdvisor`, `SessionMemoryAdvisor`; the older `MessageChatMemoryAdvisor` is deprecated).

## Tutorial

I built the bank case as a small program: an advisor that adds the account line, an advisor that records the call, and Spring's own guard for blocked words. I tested everything below on Java 21.0.5, Maven 3.9.9 and Spring AI 2.1.0. I used a stub model on purpose: no API key, the same output on every run, and it prints exactly what it receives. It proves how the chain behaves, not how good any model is.

### Step 1: the build file

One dependency is enough for `ChatClient` and advisors: `spring-ai-client-chat`, with the version from `spring-ai-bom` 2.1.0. No Spring Boot is needed for this.

```xml
    <properties>
        <maven.compiler.release>21</maven.compiler.release>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <spring-ai.version>2.1.0</spring-ai.version>
        <exec.mainClass>demo.Main</exec.mainClass>
    </properties>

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
    </dependencies>
```

The full `pom.xml` also has the `exec-maven-plugin` so the program runs with `mvn exec:java` (see `snapshot-3.png`).

### Step 2: a stub model

`ChatModel` has one method to implement, `call(Prompt)`. This one prints everything it receives and returns a fixed answer.

```java
public class StubChatModel implements ChatModel {

    @Override
    public ChatResponse call(Prompt prompt) {
        System.out.println("  [StubChatModel] prompt received:");
        for (Message message : prompt.getInstructions()) {
            System.out.println("    " + message.getMessageType() + ": " + message.getText());
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage("stub answer"))));
    }
}
```

When you are ready for a real model, replace this class with the chat model from a Spring AI provider starter. The advisors stay the same.

### Step 3: an advisor that adds the account line

`BaseAdvisor` gives you `before(...)` and `after(...)`. In `before`, `request.mutate()` makes a changed copy of the request; here it adds a system line the customer never typed.

```java
public class ContextAdvisor implements BaseAdvisor {

    @Override
    public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
        System.out.println("[ContextAdvisor  order 10] before: adding account context");
        return request.mutate()
                .prompt(request.prompt().augmentSystemMessage("Account tier: gold. Answer for a support agent."))
                .build();
    }

    @Override
    public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
        System.out.println("[ContextAdvisor  order 10] after: response passes back unchanged");
        return response;
    }

    @Override
    public int getOrder() {
        return 10;
    }
}
```

In a real app the tier would come from your customer service, not a fixed string.

### Step 4: an advisor that records the call

This one changes nothing. It prints on the way in and on the way out, and it also prints the whole chain in order, which is useful while learning.

```java
public class AuditAdvisor implements BaseAdvisor {

    @Override
    public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
        System.out.println("[AuditAdvisor    order 20] before: request seen");
        if (chain instanceof CallAdvisorChain callChain) {
            String order = callChain.getCallAdvisors().stream()
                    .map(a -> a.getName() + "(" + a.getOrder() + ")")
                    .collect(Collectors.joining(" -> "));
            System.out.println("[AuditAdvisor    order 20] chain order: " + order);
        }
        return request;
    }

    @Override
    public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
        System.out.println("[AuditAdvisor    order 20] after: response seen");
        return response;
    }

    @Override
    public int getOrder() {
        return 20;
    }
}
```

### Step 5: register the advisors and make a call

I listed the audit advisor first on purpose, to check that the order number wins over the list order.

```java
        ChatClient chatClient = ChatClient.builder(new StubChatModel())
                // Registered on purpose in the "wrong" order: Audit (20) first, Context (10) second.
                .defaultAdvisors(new AuditAdvisor(), new ContextAdvisor())
                .build();
```

```java
        String answer = chatClient.prompt()
                .user("Why was my card declined?")
                .call()
                .content();
```

Run it with `mvn -q -B exec:java`. This is the real output, unedited (`snapshot-1.png`):

```
SLF4J(W): No SLF4J providers were found.
SLF4J(W): Defaulting to no-operation (NOP) logger implementation
SLF4J(W): See https://www.slf4j.org/codes.html#noProviders for further details.
Java 21.0.5
User asks: Why was my card declined?

[ContextAdvisor  order 10] before: adding account context
[AuditAdvisor    order 20] before: request seen
[AuditAdvisor    order 20] chain order: Tool Calling Advisor(-2147483348) -> ContextAdvisor(10) -> AuditAdvisor(20) -> call(2147483647)
  [StubChatModel] prompt received:
    SYSTEM: Account tier: gold. Answer for a support agent.
    USER: Why was my card declined?
[AuditAdvisor    order 20] after: response seen
[ContextAdvisor  order 10] after: response passes back unchanged

Final answer: stub answer
```

What to read in it: the context advisor ran first although it was listed second. The model received the question plus the account line. On the way back the order reversed. The chain line also shows the two advisors Spring added: the tool advisor at the front and `call`, the model call, at the end.

### Step 6: block a question with the built-in guard

`SafeGuardAdvisor` checks the request for blocked words. If it finds one, it returns your failure message and the model is never called. I gave it order 5 so it runs before the other two.

```java
        SafeGuardAdvisor guard = SafeGuardAdvisor.builder()
                .sensitiveWords(List.of("password"))
                .failureResponse("I can't help with passwords. Please use the reset page.")
                .order(5)
                .build();

        ChatClient chatClient = ChatClient.builder(new StubChatModel())
                .defaultAdvisors(new AuditAdvisor(), new ContextAdvisor(), guard)
                .build();
```

Run it with `mvn -q -B exec:java -Dexec.mainClass=demo.GuardDemo`. Real output:

```
SLF4J(W): No SLF4J providers were found.
SLF4J(W): Defaulting to no-operation (NOP) logger implementation
SLF4J(W): See https://www.slf4j.org/codes.html#noProviders for further details.
User asks: What is my password?
Final answer: I can't help with passwords. Please use the reset page.

User asks: Why was my card declined?
[ContextAdvisor  order 10] before: adding account context
[AuditAdvisor    order 20] before: request seen
[AuditAdvisor    order 20] chain order: Tool Calling Advisor(-2147483348) -> SafeGuardAdvisor(5) -> ContextAdvisor(10) -> AuditAdvisor(20) -> call(2147483647)
  [StubChatModel] prompt received:
    SYSTEM: Account tier: gold. Answer for a support agent.
    USER: Why was my card declined?
[AuditAdvisor    order 20] after: response seen
[ContextAdvisor  order 10] after: response passes back unchanged
Final answer: stub answer
```

For the password question there is no `[StubChatModel]` line at all: the guard answered and the model was never called. Because the guard sits at order 5, the context and audit advisors did not run either. If the bank needs refused questions recorded too, give the audit advisor a lower number than the guard. The normal question went through the whole line as before.

## Things to watch

- **Order numbers, not list order.** Give every advisor its own number.
- **A refusal may not come from the model.** A guard or cache can answer before the model is reached.
- **Side effects and the tool loop.** My advisors sit behind the tool advisor. With a stub model the tool loop never runs, but with real tools an advisor behind it runs again every round. An advisor that sends an email or charges a fee belongs in front of the tool advisor, or needs a check that it already ran. I have not tested real tools or streaming here.
- **What goes where.** Jobs every call needs (logging, guards, memory, documents) go in advisors. Business rules stay in your own code. Text that matters for one question goes in that call.

## Try it

Add one advisor that only prints a line in `before` and in `after`. Give it a number, run a single call and read the order of the lines. Then change the number and run it again.
