# A Notebook for Every Customer: Chat Memory in LangChain4j

## Where this is used

Any AI app where people ask follow-up questions needs chat memory: support chats, banking and shopping assistants, help desks inside company tools, and coding assistants that keep a session going. The reason is simple. A call to a chat model is stateless. The model keeps nothing from one call to the next, so if a follow-up is going to make sense, the application has to send the earlier messages again.

## The use case: a support assistant with many customers

Picture an online shop with a support assistant. Many customers chat with it at the same time, and most of them ask more than one question.

Alice writes: "My name is Alice and my order is A-100." A moment later, in a new call, she asks: "Can I change the delivery address?" On its own, that second call carries no name and no order. The model has no idea who is asking or which order she means. That gives the application three needs.

1. **Follow-ups have to make sense.** Before each new question, the app sends the earlier messages of this conversation again, so the model can read what was said.
2. **Each customer gets their own conversation.** If the app keeps one shared list of messages for everybody, Alice's question can reach the model next to Bob's name and Bob's order. The assistant could then tell one customer about another customer's order. That is a privacy bug, not a cosmetic one.
3. **The prompt has to stay bounded.** Everything that is resent costs tokens on every call. A long conversation makes each answer slower and more expensive, and eventually it no longer fits in the model's context window.

Doing this by hand means writing lists, labels and trimming rules in every service, each one slightly different. Chat memory in LangChain4j covers all three: a separate memory per conversation, a size limit, and clear rules for what stays.


## How it works, in short

- **Stateless call.** The model only sees the messages inside the current request.
- **ChatMemory.** A list of messages for one conversation. Each turn adds the user message, sends the kept messages to the model, then adds the reply.
- **MessageWindowChatMemory.** Keeps the N most recent messages as a sliding window. The docs describe it as mostly useful for fast prototyping, because messages vary in length.
- **TokenWindowChatMemory.** Keeps the N most recent tokens instead, using a TokenCountEstimator. Messages are indivisible: one that does not fit is evicted whole.
- **@MemoryId and chatMemoryProvider.** A method parameter marked @MemoryId names the conversation, and the provider creates a separate ChatMemory for each id. Without @MemoryId, one ChatMemory serves every invocation, under the id "default".
- **System message retention.** Once added, the SystemMessage is always kept, and only one is held at a time. A different one replaces it.
- **Eviction.** When the window is full, the oldest messages are removed. The window keeps what is recent, not what is important.
- **ChatMemoryStore.** By default messages live in the application's memory and are lost on restart. A custom ChatMemoryStore persists them, and evicted messages are evicted from the store too.
- **Memory versus history.** History is everything that was said. Memory is the selected set shown to the model. LangChain4j offers memory, not history, so a full record has to be kept separately.

## Tutorial

The example is a small plain Java program built with Maven. There is no Spring Boot, no API key and no network call. This demo uses a scripted stub model that answers only from the messages visible in each request, so the only way it can "remember" anything is that chat memory sent it again.

The run below used Java 21.0.5, Maven 3.9.9 and LangChain4j 1.25.1, the latest stable release on Maven Central on the day of the build. LangChain4j needs Java 17 or newer.

### Step 1: The build file

The BOM sets one version for every LangChain4j module, and the core `langchain4j` module brings AI Services and chat memory. The exec plugin runs the main class.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>demo</groupId>
    <artifactId>langchain4j-memory</artifactId>
    <version>1.0</version>

    <properties>
        <maven.compiler.release>17</maven.compiler.release>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <maven.compiler.parameters>true</maven.compiler.parameters>
        <exec.mainClass>demo.MemoryDemo</exec.mainClass>
    </properties>

    <dependencyManagement>
        <dependencies>
            <!-- One version for every LangChain4j module -->
            <dependency>
                <groupId>dev.langchain4j</groupId>
                <artifactId>langchain4j-bom</artifactId>
                <version>1.25.1</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <dependencies>
        <!-- AI Services, ChatMemory, MessageWindowChatMemory, the message types -->
        <dependency>
            <groupId>dev.langchain4j</groupId>
            <artifactId>langchain4j</artifactId>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.codehaus.mojo</groupId>
                <artifactId>exec-maven-plugin</artifactId>
                <version>3.5.0</version>
                <configuration>
                    <mainClass>${exec.mainClass}</mainClass>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
```

### Step 2: The AI Service interface

LangChain4j writes the implementation of this interface. The system message holds short house rules. The `@MemoryId` parameter says whose conversation each call belongs to. Extending `ChatMemoryAccess` adds `getChatMemory(id)` and `evictChatMemory(id)`, which the example uses to print what is left in memory.

```java
package demo;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.memory.ChatMemoryAccess;

/**
 * The AI Service. LangChain4j writes the implementation.
 * @MemoryId says whose conversation each call belongs to.
 * ChatMemoryAccess adds getChatMemory(id) and evictChatMemory(id).
 */
public interface SupportAssistant extends ChatMemoryAccess {

    @SystemMessage("You are a polite support assistant. Answer only from this conversation.")
    String chat(@MemoryId String memoryId, @UserMessage String message);
}
```

### Step 3: A stub model that keeps no state

The stub has no fields. It reads only `request.messages()`. If the latest message asks for the name and order, it searches the visible messages for "My name is X and my order is Y". Otherwise it acknowledges. It also prints how many messages each request carried.

```java
package demo;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A SCRIPTED STAND-IN for a real chat model, so the demo runs with no API key and no network.
 * It is honestly stateless: it has no fields, and each answer is built only from the
 * messages inside the request it receives. Whatever it "remembers" was sent to it again.
 */
public class ScriptedStubModel implements ChatModel {

    private static final Pattern DETAILS =
            Pattern.compile("My name is (\\w+) and my order is ([\\w-]+)");

    @Override
    public ChatResponse doChat(ChatRequest request) {
        List<ChatMessage> visible = request.messages();
        System.out.println("  [model sees " + visible.size() + " messages]");

        String latest = ((UserMessage) visible.get(visible.size() - 1)).singleText();

        if (latest.equals("What is my name and order?")) {
            // Look for the details in the visible messages only
            for (ChatMessage message : visible) {
                if (message instanceof UserMessage user) {
                    Matcher m = DETAILS.matcher(user.singleText());
                    if (m.find()) {
                        return reply("Your name is " + m.group(1) + " and your order is " + m.group(2) + ".");
                    }
                }
            }
            return reply("I can't see your name or order in the current memory.");
        }
        return reply("Noted.");
    }

    private static ChatResponse reply(String text) {
        return ChatResponse.builder().aiMessage(AiMessage.from(text)).build();
    }
}
```

![The stub model scans only the messages in the request](snapshot-2.png)

### Step 4: Wire one memory per customer

The provider creates a `MessageWindowChatMemory` with a deliberately small window of 6 messages for each memory id.

```java
SupportAssistant assistant = AiServices.builder(SupportAssistant.class)
        .chatModel(new ScriptedStubModel())
        // One notebook per memory id, each keeping only the 6 most recent messages
        .chatMemoryProvider(memoryId -> MessageWindowChatMemory.withMaxMessages(6))
        .build();
```

![The AI Service and the wiring with @MemoryId, chatMemoryProvider and maxMessages 6](snapshot-1.png)

### Step 5: Two customers, interleaved

Alice and Bob take turns, so isolation is visible.

```java
System.out.println("== Part 1: two customers, interleaved ==");
ask(assistant, "alice", "My name is Alice and my order is A-100.");
ask(assistant, "bob", "My name is Bob and my order is B-200.");
ask(assistant, "alice", "What is my name and order?");
ask(assistant, "bob", "What is my name and order?");
```

Run it:

```
mvn -q compile exec:java
```

```
== Part 1: two customers, interleaved ==
alice > My name is Alice and my order is A-100.
  [model sees 2 messages]
  assistant > Noted.
bob > My name is Bob and my order is B-200.
  [model sees 2 messages]
  assistant > Noted.
alice > What is my name and order?
  [model sees 4 messages]
  assistant > Your name is Alice and your order is A-100.
bob > What is my name and order?
  [model sees 4 messages]
  assistant > Your name is Bob and your order is B-200.
```

What to look for: Alice is answered with Alice and A-100, Bob with Bob and B-200, and neither answer contains the other customer's details. Each question reached the model with only its own conversation: the system message, the customer's first message, the acknowledgement and the new question.

### Step 6: Push the early detail out of the window

Alice now asks six more questions on other topics, then asks for her name and order again.

```java
System.out.println("== Part 2: six more exchanges for Alice ==");
String[] topics = {
        "When will my parcel arrive?",
        "How do returns work?",
        "Is there a warranty?",
        "Is the packaging recyclable?",
        "Can I get an invoice?",
        "Do you offer gift wrap?"
};
for (String topic : topics) {
    ask(assistant, "alice", topic);
}
ask(assistant, "alice", "What is my name and order?");
```

```
== Part 2: six more exchanges for Alice ==
alice > When will my parcel arrive?
  [model sees 6 messages]
  assistant > Noted.
alice > How do returns work?
  [model sees 7 messages]
  assistant > Noted.
alice > Is there a warranty?
  [model sees 7 messages]
  assistant > Noted.
alice > Is the packaging recyclable?
  [model sees 7 messages]
  assistant > Noted.
alice > Can I get an invoice?
  [model sees 7 messages]
  assistant > Noted.
alice > Do you offer gift wrap?
  [model sees 7 messages]
  assistant > Noted.
alice > What is my name and order?
  [model sees 7 messages]
  assistant > I can't see your name or order in the current memory.
```

What to look for: the last answer says the name and order are not visible in the current memory. Her first message was evicted once the window filled. Note the counts: from the second question on, each request carried 7 messages, one more than the window. A separate check printed both numbers per call: the stored memory stayed at 6, and the request carried those 6 kept messages plus the new question.

### Step 7: Print what is left in memory

`getChatMemory(id)` comes from `ChatMemoryAccess`.

```java
private static void printMemory(SupportAssistant assistant, String id) {
    var messages = assistant.getChatMemory(id).messages();
    System.out.println("== Memory for " + id + " (" + messages.size() + " messages) ==");
    for (ChatMessage message : messages) {
        System.out.println("  " + label(message) + " | " + text(message));
    }
}
```

```
== Memory for alice (6 messages) ==
  SYSTEM | You are a polite support assistant. Answer only from this conversation.
  AI     | Noted.
  USER   | Do you offer gift wrap?
  AI     | Noted.
  USER   | What is my name and order?
  AI     | I can't see your name or order in the current memory.

== Memory for bob (5 messages) ==
  SYSTEM | You are a polite support assistant. Answer only from this conversation.
  USER   | My name is Bob and my order is B-200.
  AI     | Noted.
  USER   | What is my name and order?
  AI     | Your name is Bob and your order is B-200.
```

What to look for: Alice's memory holds 6 messages, and the system message is still there at the top. In this run the system message counted as one of the 6. Her first exchange is gone. Bob's memory still holds his name and order, because his conversation is shorter.

![The full run: Alice and Bob answered separately, Alice's detail gone, her final memory with the system message retained](snapshot-3.png)


## Things to watch

- **One shared memory leaks across users.** A single ChatMemory for the whole service is one conversation for everyone. Use @MemoryId with a chatMemoryProvider.
- **A missing @MemoryId merges everyone.** Without it, every call uses the memory with the id "default".
- **The window keeps the recent, not the important.** An order number from the first message falls out exactly like small talk. Size the window by what follow-ups really need.
- **Durable facts belong in a system of record.** Fetch the order from the database when it is needed. Do not trust whatever is still in the chat window.
- **Default storage is in memory.** It is lost on restart. A ChatMemoryStore persists it, and eviction reaches the store as well.
- **Evict finished conversations.** Memories created by the provider pile up; `evictChatMemory(id)` removes one.
- **No concurrent calls with the same memory id.** The docs warn it can corrupt that memory, and nothing prevents it.
- **Take the memory id from the authenticated session.** Never from a value the client can choose.
- **What was not tested.** The stub proves the bookkeeping, not how a real model answers. TokenWindowChatMemory and a persistent store were not part of this run.

## Try it

Take a chat feature that is already running and check where its memory id comes from. If it is missing, or the user can choose it, fix that first.
