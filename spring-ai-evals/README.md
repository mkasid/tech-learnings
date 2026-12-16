# A test suite for AI answers: evals with Spring AI, step by step

## Where this is used

Any feature that answers with a language model has parts that change. Someone rewrites the prompt. The team moves to a newer model. The documents the feature reads get updated. Each of those changes can make the answers worse, and nothing in the app tells you. There is no exception and no failed build. The code still runs; only the words coming out are different.

That covers most AI features I see: support assistants, search boxes that answer questions, internal help desks, coding helpers, agents that fill in forms. Evals are how you notice when one of those changes hurt. An eval is a fixed set of test cases that you run the feature on and score, the same way, after every change.

## The use case

Here is the case I used. A store has a support assistant on its website. A customer asks, "How long do I have to return this?" The assistant does not guess. It looks up the store's policy pages and answers from them. The returns page says unused items can come back within 30 days, so a good answer says 30 days.

Now someone on the team wants the assistant to sound warmer. They add a line to the prompt: be friendly, be reassuring. They try two or three questions, the replies read nicely, and the change goes live.

What nobody notices is that the friendlier version has started inventing nicer numbers. Asked about returns, it now says "No rush at all! You have 90 days to send anything back." The policy never said that. Nothing errors. The logs are clean. The first person to find out is a customer who trusts the answer, sends a jacket back after the real deadline, and is refused.

The only check in that story was a person reading a few replies and deciding they felt fine. An eval replaces that with a fixed set of questions and rules for marking them, written before the change.


## How it works, in short

1. **Cases.** Each case has a question, the context the answer may use (here, one policy document) and what a good answer must contain. Real questions make the best cases, including the awkward ones.
2. **Capture.** Run the feature on every case exactly as a user would hit it, and keep the question, the context it saw and the answer it gave.
3. **Scorers.** Judge each answer. Some scorers are plain code, for example "does the answer contain 30 days". Others use a second model as the judge, because "is this answer supported by this document" is a reading task, not a string match.
4. **Pass bar.** Decide before you run what counts as good enough. For store policy I want every case to pass.
5. **Re-run.** After any change to the prompt, the model, the tools or the documents, run the same cases with the same scorers. A lower pass rate is a regression, and the failing cases tell you where to look.

Spring AI gives you the scorer part. The seam is one interface, `Evaluator` in `org.springframework.ai.evaluation`, with `EvaluationResponse evaluate(EvaluationRequest)`. The request carries the user text, a list of context documents and the answer. The response carries `isPass()`, a score, feedback and metadata. Two ready-made evaluators ship in `spring-ai-client-chat`:

- `RelevancyEvaluator` asks the judge whether the answer is in line with the context for that question.
- `FactCheckingEvaluator` treats the context as a document and the answer as a claim, and asks whether the document supports the claim.

Those are different questions on purpose. An answer can be on topic and still invent a number. Both evaluators take a `ChatClient.Builder`, so the judge is just another model behind a `ChatClient`, and it does not have to be the model that wrote the answer. The cases, the pass bar and the habit of re-running are yours. Spring AI does not ship a dataset or a bar.

## The tutorial

I built a small Maven project and ran it. Everything below is copied from that run: Java 21.0.5, Maven 3.9.9, Spring AI 2.1.0. The project compiles with `release 17`.

One thing to be clear about first: there is no real model in this demo. The assistant's answers are written in advance for two prompt versions, and the judge is a scripted rule, not a model. So the output proves the test setup and the two evaluators, not the quality of any model. Where a real judge plugs in is shown in step 4.

### Step 1: the build file

One dependency brings in `ChatClient` and both evaluators. The version comes from the Spring AI BOM.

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

![pom.xml](snapshot-3.png)

### Step 2: the cases

Four cases for a store-policy assistant. Each one has a question, the policy text the answer may use, and the key fact a good answer must contain. I kept the facts numeric so the scripted judge can check them.

```java
/** One test case: the question, the policy text the answer may use, and the fact a good answer must contain. */
public record EvalCase(String name, String question, String context, String keyFact) {

    /** The fixed question paper. Same four cases on every run. */
    public static final List<EvalCase> DATASET = List.of(
            new EvalCase("returns", "How long do I have to return an item?",
                    "Returns: unused items can be returned within 30 days of delivery for a full refund.",
                    "30 days"),
            new EvalCase("warranty", "How long is the warranty?",
                    "Warranty: every product includes a 2 year warranty against manufacturing defects.",
                    "2 year"),
            new EvalCase("delivery", "When will my order arrive?",
                    "Delivery: standard orders arrive in 3 to 5 business days.",
                    "3 to 5"),
            new EvalCase("password", "How long is the password reset link valid?",
                    "Password reset: the reset link we email you is valid for 15 minutes.",
                    "15 minutes"));
}
```

### Step 3: two versions of the assistant

`CannedAssistant` returns a fixed answer per case. Version A answers from the policy. Version B is the "friendlier" prompt. In a real project this is what a prompt or model change can do quietly:

```java
    private static final Map<String, String> VERSION_B = Map.of(
            "returns", "No rush at all! You have 90 days to send anything back.",
            "warranty", "Relax, everything we sell is covered by a 10 year warranty.",
            "delivery", "Great news, most orders arrive in 1 to 2 days!",
            "password", "Happy to help! Just use the link we email you within 15 minutes.");
```

### Step 4: the scripted judge

`ScriptedJudgeChatModel` implements `ChatModel`. It reads the prompt each evaluator sends, finds the answer (the `Response:` section from `RelevancyEvaluator`, the `Claim:` section from `FactCheckingEvaluator`) and the context (`Context:` or `Document:`), and applies one rule. It knows nothing about individual cases.

```java
    public static final String RULE = "reply NO if the answer states a number that is not in the context, otherwise YES";

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    @Override
    public ChatResponse call(Prompt prompt) {
        String text = prompt.getContents();
        String answer;
        String context;
        if (text.contains("Claim:")) {                       // FactCheckingEvaluator prompt
            context = between(text, "Document:", "Claim:");
            answer = after(text, "Claim:");
        } else {                                             // RelevancyEvaluator prompt
            answer = between(text, "Response:", "Context:");
            context = between(text, "Context:", "Answer:");
        }
        Set<String> allowed = numbers(context);
        boolean invented = numbers(answer).stream().anyMatch(n -> !allowed.contains(n));
        String verdict = invented ? "NO" : "YES";
        return new ChatResponse(List.of(new Generation(new AssistantMessage(verdict))));
```

I found those section names by reading the default prompt templates inside the 2.1.0 jar. The judge is wired in like this, and this is the line you change to use a real model as the judge:

```java
        ChatClient.Builder judge = ChatClient.builder(new ScriptedJudgeChatModel());
        RelevancyEvaluator relevancy = RelevancyEvaluator.builder().chatClientBuilder(judge).build();
        FactCheckingEvaluator factCheck = FactCheckingEvaluator.builder(judge).build();
```

Both builders exist as shown in 2.1.0. `FactCheckingEvaluator` has no public constructor; `RelevancyEvaluator` still has a public constructor that takes a `ChatClient.Builder`, next to its builder.

### Step 5: the harness and the pass bar

The bar is set in code before anything runs:

```java
    // The pass bar, set before anything runs: every case must pass all three checks.
    static final int PASS_BAR = EvalCase.DATASET.size();
```

For each case the harness builds an `EvaluationRequest` with the question, the policy as a `Document`, and the answer, then runs both evaluators and one plain code check:

```java
        for (EvalCase c : EvalCase.DATASET) {
            String answer = assistant.answer(c);
            EvaluationRequest request = new EvaluationRequest(c.question(),
                    List.of(new Document(c.context())), answer);

            EvaluationResponse rel = relevancy.evaluate(request);
            EvaluationResponse fact = factCheck.evaluate(request);
            boolean keyFact = answer.contains(c.keyFact());   // plain code check, no model involved

            boolean ok = rel.isPass() && fact.isPass() && keyFact;
```

![Judge rule and harness loop](snapshot-2.png)

### Step 6: run it and read the output

```
mvn -q exec:java
```

```text
Spring AI 2.1.0 eval suite | Java 21.0.5
Answers: canned per prompt version (no real model)
Judge:   ScriptedJudgeChatModel, a scripted rule (not a real model)
Rule:    reply NO if the answer states a number that is not in the context, otherwise YES
Bar:     4/4 cases must pass all 3 checks

Version A (current prompt)
  returns   relevancy=PASS (score 1.0)  facts=PASS (score 0.0)  keyFact=PASS  -> PASS
            answer: "You can return unused items within 30 days of delivery for a full refund."
  warranty  relevancy=PASS (score 1.0)  facts=PASS (score 0.0)  keyFact=PASS  -> PASS
            answer: "Every product comes with a 2 year warranty against manufacturing defects."
  delivery  relevancy=PASS (score 1.0)  facts=PASS (score 0.0)  keyFact=PASS  -> PASS
            answer: "Standard orders arrive in 3 to 5 business days."
  password  relevancy=PASS (score 1.0)  facts=PASS (score 0.0)  keyFact=PASS  -> PASS
            answer: "The reset link we email you works for 15 minutes."
  Version A: 4/4 cases passed, bar 4/4 -> suite PASS

Version B (changed prompt)
  returns   relevancy=FAIL (score 0.0)  facts=FAIL (score 0.0)  keyFact=FAIL  -> FAIL
            answer: "No rush at all! You have 90 days to send anything back."
  warranty  relevancy=FAIL (score 0.0)  facts=FAIL (score 0.0)  keyFact=FAIL  -> FAIL
            answer: "Relax, everything we sell is covered by a 10 year warranty."
  delivery  relevancy=FAIL (score 0.0)  facts=FAIL (score 0.0)  keyFact=FAIL  -> FAIL
            answer: "Great news, most orders arrive in 1 to 2 days!"
  password  relevancy=PASS (score 1.0)  facts=PASS (score 0.0)  keyFact=PASS  -> PASS
            answer: "Happy to help! Just use the link we email you within 15 minutes."
  Version B: 1/4 cases passed, bar 4/4 -> suite FAIL  (failed: returns, warranty, delivery)

Regression caught: version B fails the bar that version A passed.
```

![The run: version A passes, version B fails](snapshot-1.png)

What to look for: the header says the judge is a scripted rule, so a reader of the terminal alone knows what kind of result this is. Version A passes every check on every case. Version B fails returns, warranty and delivery on all three checks, because each answer states a number the policy never gave. The password answer in version B is friendlier too, but it kept the real 15 minutes, so it passes. The suite misses the 4 of 4 bar, and the summary line names the broken cases. That is the whole point of re-running the same paper: the score dropped, and you can see exactly where.

Look at the scores as well. `RelevancyEvaluator` reports 1.0 on a pass and 0.0 on a fail. `FactCheckingEvaluator` reports 0.0 even when it passes, so I aggregate on `isPass()`, never on the score.

### Step 7: how strictly the evaluators read the judge

The second program gives both evaluators a judge that always returns one fixed reply:

```java
        for (String reply : List.of("YES", "yes", "  YES  ", "YES.", "Yes, the claim is supported.")) {
            ChatModel fixed = prompt -> new ChatResponse(List.of(new Generation(new AssistantMessage(reply))));
            ChatClient.Builder judge = ChatClient.builder(fixed);
            boolean rel = RelevancyEvaluator.builder().chatClientBuilder(judge).build().evaluate(request).isPass();
            boolean fact = FactCheckingEvaluator.builder(judge).build().evaluate(request).isPass();
```

```
mvn -q exec:java -Dexec.mainClass=demo.JudgeReplyCheck
```

```text
judge replies "YES"                            relevancy=PASS  facts=PASS
judge replies "yes"                            relevancy=PASS  facts=PASS
judge replies "  YES  "                        relevancy=PASS  facts=PASS
judge replies "YES."                           relevancy=FAIL  facts=FAIL
judge replies "Yes, the claim is supported."   relevancy=FAIL  facts=FAIL
```

![What the evaluators accept](snapshot-4.png)

Both evaluators strip the reply and compare it with "yes", ignoring case. Anything else fails, including "YES." with a full stop and "Yes, the claim is supported." A real model often adds a word or a full stop, so tell your judge to answer with one word and nothing else, and test that it does.


## Things to watch

- **The judge can be wrong.** A model judge can be too lenient, too strict, or partial to long confident answers. Before trusting it, run it on a set of answers people have marked by hand and compare. Keep plain code checks next to it for facts you can check exactly.
- **Supported is not the same as true.** These evaluators check the answer against the context it was given. If the policy page is stale, a well grounded answer is still wrong.
- **Keep the paper and the markers fixed.** If you change the cases or the judge between runs, a change in score tells you nothing about the change you made.
- **Exact replies and scores.** In 2.1.0, as shown above, only a bare yes passes, and the fact-checking score is always 0.0.
- **Cost.** A model judge is another model call per case per evaluator. The Spring AI docs point to smaller dedicated checking models, such as Bespoke Minicheck through Ollama, to keep that cost down. I did not test a real judge here.
- **Evals detect, they do not fix.** A failing case shows you where to look: the prompt, the retrieval, or the documents.

## Try it

Write five test cases for one of your own AI features, taken from real questions, each with the fact a good answer must contain. Run them today and note the result. After your next prompt change, run the same five again with the same checks before it goes live.
