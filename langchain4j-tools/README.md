# The Model Asks, Your Code Runs: Tool Calling with LangChain4j

A language model knows a lot of general things, but it knows nothing about your live bookings, orders or accounts, and it has no way into your systems. Tool calling is how a Java assistant gets that data without guessing. You declare a few Java methods as tools. When a question needs live data, the model replies with a request naming one tool and its arguments. Your application runs that method, sends the result back, and only then does the model write the answer.

In this post I build a small, runnable example with LangChain4j AI Services and walk through what happens at each step, including one thing that tripped me up on the first run.

## Where this is used

Tool calling shows up wherever an assistant has to answer from systems that change:

- travel and booking support ("what is the status of my booking?")
- order tracking in online shops
- account questions at a bank
- internal help desks that look up tickets, assets or people

In each case the facts live in a database or a service, not in the model.

## The use case

Take a travel company with a support assistant on its website. A customer types: "What is the status of booking BK-1042?"

To answer, the app has to do three things:

1. Find the reference in the question.
2. Look up that booking in the booking system.
3. Say what the record says, and nothing more.

A model on its own can do the first and the third, but not the second. It has never seen this company's bookings and cannot reach the booking system. So one of two things happens. It says it cannot check, which helps nobody. Or it writes something that sounds right, like "Your booking is confirmed, have a great trip", when the booking was cancelled last week. Nothing errors, and the customer believes it.

The old fix is to do the middle step by hand: code that spots each kind of question, pulls the reference out with a regular expression, calls the right system and pastes the result into the prompt. Every new kind of question needs new parsing code, and the way real customers phrase things keeps breaking it.

Tool calling turns this around. You tell the model which lookups exist. When a question needs one, the model asks for it by name, with the reference. Your code runs the lookup with your own checks, and the answer is built from the real record. If there is no record, the honest answer is "not found".


## How it works, in short

I think of it as a hotel front desk with a records room behind a hatch. The receptionist (the model) talks to the guest but is not allowed into the records room. The clerk (your Java method) is the only one who touches the files.

In LangChain4j terms:

1. You annotate a Java method with `@Tool` and describe it, and describe each parameter with `@P`.
2. When you build an AI Service with `.tools(...)`, LangChain4j turns each `@Tool` method into a `ToolSpecification` (name, description, parameter schema) and sends those specifications with every request to the model.
3. For a question that needs data, the model does not answer yet. It returns an `AiMessage` holding a `ToolExecutionRequest`: the tool name and the arguments as JSON. The LangChain4j docs are explicit that models cannot call the tool themselves; they express the intent to call it.
4. The AI Service runs the matching Java method with those arguments. This is your code, with your validation and your access rules.
5. The return value goes back to the model as a `ToolExecutionResultMessage`, together with the earlier messages. A `String` is sent as is, other return types are converted to JSON, and a `void` method sends "Success".
6. The model writes the final answer from that result.

LangChain4j also has a low level way (a `ChatModel` plus `ToolSpecification` objects, where you execute the requests yourself). This post uses the high level one, AI Services, where LangChain4j runs the loop for you.

## The tutorial

### Step 1: the build file

A plain Maven project, Java 17 or newer, one dependency. I used `dev.langchain4j:langchain4j` 1.25.0, which resolved from Maven Central when I built this. I compiled with release 17 and ran it on Java 21.0.5.

```xml
    <properties>
        <maven.compiler.release>17</maven.compiler.release>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <!-- Keep real parameter names (bookingRef, not arg0) so the tool's
             parameter schema matches the arguments the model sends -->
        <maven.compiler.parameters>true</maven.compiler.parameters>
        <langchain4j.version>1.25.0</langchain4j.version>
        <exec.mainClass>demo.BookingDemo</exec.mainClass>
    </properties>

    <dependencies>
        <!-- AI Services, @Tool, @P, ChatModel and the message types -->
        <dependency>
            <groupId>dev.langchain4j</groupId>
            <artifactId>langchain4j</artifactId>
            <version>${langchain4j.version}</version>
        </dependency>
    </dependencies>
```

Look at `maven.compiler.parameters`. I did not have it at first, and step 7 shows what happened.

### Step 2: the assistant interface

LangChain4j builds the implementation of this interface at run time.

```java
package demo;

/**
 * The AI Service interface. LangChain4j builds the implementation at run time.
 */
public interface Assistant {

    String chat(String userMessage);
}
```

### Step 3: the tool

One method, described in plain words, with the parameter described too. It reads a small in-memory map of sample bookings (not real records), checks the reference format first, and returns "No booking found ..." for anything it does not know.

```java
    @Tool("Look up a booking by its reference number and return its status")
    public String findBooking(@P("The booking reference, for example BK-1042") String bookingRef) {
        String result;
        if (bookingRef == null || !REF_FORMAT.matcher(bookingRef.trim()).matches()) {
            result = "Invalid booking reference: " + bookingRef + ". Expected the format BK-1234.";
        } else {
            String status = BOOKINGS.get(bookingRef.trim());
            result = status != null ? status : "No booking found for reference " + bookingRef.trim();
        }
        System.out.println("JAVA TOOL RAN:        findBooking(\"" + bookingRef + "\")");
        System.out.println("                      returned \"" + result + "\"");
        return result;
    }
```

The description matters more than it looks. The model picks a tool from the name, the description and the parameter descriptions. The docs give a good rule of thumb: if a human can understand what the tool is for and how to use it, the model probably can too.

### Step 4: a stand-in for the model

I did not want this demo to need an API key, and I wanted the run to be the same every time. So instead of a real model I used a scripted stand-in, `ScriptedStubModel`, which implements LangChain4j's `ChatModel` interface. Be clear about what it is: it follows a fixed script and decides nothing. On the first call it finds the reference in the question and returns a request for `findBooking`. Once a tool result is in the messages, it writes the answer from that result only. A real model makes the tool choice itself, and can get it wrong.

```java
    public ChatResponse doChat(ChatRequest request) {
        List<ChatMessage> messages = request.messages();
        ChatMessage last = messages.get(messages.size() - 1);

        if (last instanceof ToolExecutionResultMessage result) {
            System.out.println("MODEL GOT RESULT:     " + result.toolName() + " -> \"" + result.text() + "\"");
            return reply(AiMessage.from(finalAnswer(result.text())));
        }

        for (ToolSpecification spec : request.toolSpecifications()) {
            System.out.println("TOOLS OFFERED:        " + spec.name() + " - " + spec.description());
        }

        String question = ((UserMessage) last).singleText();
        Matcher m = REF.matcher(question);
        if (!m.find()) {
            return reply(AiMessage.from("Please tell me your booking reference, for example BK-1042."));
        }

        ToolExecutionRequest toolRequest = ToolExecutionRequest.builder()
                .id("call-1")
                .name("findBooking")
                .arguments("{\"bookingRef\":\"" + m.group() + "\"}")
                .build();
        System.out.println("MODEL REQUESTED TOOL: " + toolRequest.name() + " " + toolRequest.arguments());
        return reply(AiMessage.from(toolRequest));
    }
```

Notice that it reads `request.toolSpecifications()`. That is the list LangChain4j built from the `@Tool` annotation in step 3, and it is what a real model would see.

### Step 5: wire it and ask two questions

```java
        Assistant assistant = AiServices.builder(Assistant.class)
                .chatModel(new ScriptedStubModel())
                .tools(new BookingTools())
                .build();

        ask(assistant, "What is the status of booking BK-1042?");
        ask(assistant, "What is the status of booking BK-9999?");
```

Run it from the project folder:

```
mvn -q compile exec:java
```

(SLF4J prints three warning lines at the start because no logger is configured. They are harmless and I left them out below.)

### Step 6: read the output

The known reference (snapshot-1.png):

```
CUSTOMER ASKED:       What is the status of booking BK-1042?
TOOLS OFFERED:        findBooking - Look up a booking by its reference number and return its status
MODEL REQUESTED TOOL: findBooking {"bookingRef":"BK-1042"}
JAVA TOOL RAN:        findBooking("BK-1042")
                      returned "CONFIRMED, Calgary to Vancouver, 14 Jan 2027, 2 passengers"
MODEL GOT RESULT:     findBooking -> "CONFIRMED, Calgary to Vancouver, 14 Jan 2027, 2 passengers"
FINAL ANSWER:         Your booking is CONFIRMED, Calgary to Vancouver, 14 Jan 2027, 2 passengers.
```

What to look for, in order: the tool list that LangChain4j offered (built from the annotation), the model side asking for `findBooking` with `{"bookingRef":"BK-1042"}`, the Java method actually running and returning the status, and the final answer using that status. The model side never touched the data.

The unknown reference (snapshot-2.png):

```
CUSTOMER ASKED:       What is the status of booking BK-9999?
TOOLS OFFERED:        findBooking - Look up a booking by its reference number and return its status
MODEL REQUESTED TOOL: findBooking {"bookingRef":"BK-9999"}
JAVA TOOL RAN:        findBooking("BK-9999")
                      returned "No booking found for reference BK-9999"
MODEL GOT RESULT:     findBooking -> "No booking found for reference BK-9999"
FINAL ANSWER:         No booking found for reference BK-9999. I can't see a status for it, so please check the reference.
```

Here the tool comes back with "No booking found for reference BK-9999", and the final answer says exactly that. There is no invented status. Allowing the tool result to say "not found", and making the answer respect it, is the whole point.

The tool code and the wiring are in snapshot-3.png.

### Step 7: what went wrong on my first run

My first run printed this (snapshot-4.png):

```
CUSTOMER ASKED:       What is the status of booking BK-1042?
TOOLS OFFERED:        findBooking - Look up a booking by its reference number and return its status
MODEL REQUESTED TOOL: findBooking {"bookingRef":"BK-1042"}
JAVA TOOL RAN:        findBooking("null")
                      returned "Invalid booking reference: null. Expected the format BK-1234."
MODEL GOT RESULT:     findBooking -> "Invalid booking reference: null. Expected the format BK-1234."
FINAL ANSWER:         Invalid booking reference: null. Expected the format BK-1234.. I can't see a status for it, so please check the reference.

CUSTOMER ASKED:       What is the status of booking BK-9999?
TOOLS OFFERED:        findBooking - Look up a booking by its reference number and return its status
MODEL REQUESTED TOOL: findBooking {"bookingRef":"BK-9999"}
JAVA TOOL RAN:        findBooking("null")
                      returned "Invalid booking reference: null. Expected the format BK-1234."
MODEL GOT RESULT:     findBooking -> "Invalid booking reference: null. Expected the format BK-1234."
FINAL ANSWER:         Invalid booking reference: null. Expected the format BK-1234.. I can't see a status for it, so please check the reference.
```

The model side sent `bookingRef`, but my method received `null`. The reason: without the `-parameters` compiler flag, Java does not keep parameter names in the class file, so LangChain4j named the parameter `arg0` in the `ToolSpecification`. The argument called `bookingRef` matched nothing. The LangChain4j docs mention this. There are two fixes: compile with `-parameters` (the `maven.compiler.parameters` line in step 1), or name the parameter yourself with `@P(name = "bookingRef", value = "...")`.

I was glad the format check was inside the tool. It turned a silent `null` into a clear "Invalid booking reference" result before any lookup happened.


## Things to watch

- **Descriptions decide tool choice.** Write the tool and parameter descriptions for a person. Vague descriptions lead to the wrong tool, or none.
- **Arguments are untrusted.** They come from the model, so treat them like anything a user types. Validate the format inside the tool, and check that this customer is allowed to see this booking. The model asking for a record is not permission to return it.
- **Required parameters can still arrive missing.** The docs say "required" is advisory. In LangChain4j 1.x a missing primitive goes to the tool arguments error handler, but a missing object parameter can arrive as `null`. My first run is a version of this.
- **Not all models support tools,** and support quality varies. Check your provider before you design around it.
- **Keep tools read only where you can.** A tool that changes data, sends a message or moves money needs much stronger controls, such as a person approving each call. In the 1.25.0 jar I can see a `requiresApproval` attribute on `@Tool` and a `toolCallApprover(...)` method on the AI Services builder, but I did not test them here.
- **What I did not test:** a real model. The stand-in proves the plumbing (the specification, the request, the method call, the result going back), not how well any model chooses tools.

## Try it

Take one read-only lookup from your own app, mark it as a tool with a clear description, and watch what arguments arrive.
