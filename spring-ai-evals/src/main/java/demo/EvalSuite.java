package demo;

import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.evaluation.FactCheckingEvaluator;
import org.springframework.ai.chat.evaluation.RelevancyEvaluator;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.ai.evaluation.EvaluationResponse;

/** Runs the same four cases against two prompt versions and compares each with a pass bar set in advance. */
public class EvalSuite {

    // The pass bar, set before anything runs: every case must pass all three checks.
    static final int PASS_BAR = EvalCase.DATASET.size();

    public static void main(String[] args) {
        ChatClient.Builder judge = ChatClient.builder(new ScriptedJudgeChatModel());
        RelevancyEvaluator relevancy = RelevancyEvaluator.builder().chatClientBuilder(judge).build();
        FactCheckingEvaluator factCheck = FactCheckingEvaluator.builder(judge).build();

        System.out.println("Spring AI 2.1.0 eval suite | Java " + System.getProperty("java.version"));
        System.out.println("Answers: canned per prompt version (no real model)");
        System.out.println("Judge:   ScriptedJudgeChatModel, a scripted rule (not a real model)");
        System.out.println("Rule:    " + ScriptedJudgeChatModel.RULE);
        System.out.println("Bar:     " + PASS_BAR + "/" + EvalCase.DATASET.size() + " cases must pass all 3 checks");

        boolean a = runVersion("A", "current prompt", relevancy, factCheck);
        boolean b = runVersion("B", "changed prompt", relevancy, factCheck);

        System.out.println();
        System.out.println(b ? "No regression found." : "Regression caught: version B fails the bar that version A passed.");
    }

    static boolean runVersion(String version, String label, RelevancyEvaluator relevancy,
            FactCheckingEvaluator factCheck) {
        CannedAssistant assistant = new CannedAssistant(version);
        System.out.println();
        System.out.println("Version " + version + " (" + label + ")");
        int passed = 0;
        List<String> failed = new ArrayList<>();
        for (EvalCase c : EvalCase.DATASET) {
            String answer = assistant.answer(c);
            EvaluationRequest request = new EvaluationRequest(c.question(),
                    List.of(new Document(c.context())), answer);

            EvaluationResponse rel = relevancy.evaluate(request);
            EvaluationResponse fact = factCheck.evaluate(request);
            boolean keyFact = answer.contains(c.keyFact());   // plain code check, no model involved

            boolean ok = rel.isPass() && fact.isPass() && keyFact;
            if (ok) {
                passed++;
            } else {
                failed.add(c.name());
            }
            System.out.printf("  %-9s relevancy=%s (score %.1f)  facts=%s (score %.1f)  keyFact=%s  -> %s%n",
                    c.name(), verdict(rel.isPass()), rel.getScore(), verdict(fact.isPass()), fact.getScore(),
                    verdict(keyFact), verdict(ok));
            System.out.println("            answer: \"" + answer + "\"");
        }
        boolean suitePass = passed >= PASS_BAR;
        System.out.printf("  Version %s: %d/%d cases passed, bar %d/%d -> suite %s%s%n", version, passed,
                EvalCase.DATASET.size(), PASS_BAR, EvalCase.DATASET.size(), verdict(suitePass),
                failed.isEmpty() ? "" : "  (failed: " + String.join(", ", failed) + ")");
        return suitePass;
    }

    static String verdict(boolean pass) {
        return pass ? "PASS" : "FAIL";
    }
}
