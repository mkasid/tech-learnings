# spring-ai-evals

A small eval suite for a store-policy assistant, built on Spring AI 2.1.0 evaluators.

- Four fixed cases (question, policy text, key fact) in `EvalCase.java`.
- Two prompt versions with canned answers in `CannedAssistant.java`. Version B is a "friendlier" prompt that invents numbers.
- `ScriptedJudgeChatModel.java` is a scripted judge, not a real model. Its one rule: reply NO if the answer states a number that is not in the context, otherwise YES.
- `EvalSuite.java` runs `RelevancyEvaluator`, `FactCheckingEvaluator` and a plain key-fact check on every case, then compares each version with a pass bar set in code.
- `JudgeReplyCheck.java` shows how strictly the evaluators read the judge's reply.

No API key and no network calls at run time. The results prove the harness, not the quality of any model.

## Run

Needs Java 17 or newer and Maven.

```
mvn -q exec:java
mvn -q exec:java -Dexec.mainClass=demo.JudgeReplyCheck
```

`run-output.txt` and `reply-check-output.txt` hold the output of the two commands (Java 21.0.5, Maven 3.9.9).

To use a real judge, replace `new ScriptedJudgeChatModel()` in `EvalSuite.java` with a real `ChatModel`, for example one from the Spring AI OpenAI or Ollama module.
