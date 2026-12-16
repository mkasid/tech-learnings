package demo;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.evaluation.FactCheckingEvaluator;
import org.springframework.ai.chat.evaluation.RelevancyEvaluator;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;

/** How strictly do the two evaluators read the judge's reply? A judge that always gives one fixed reply. */
public class JudgeReplyCheck {

    public static void main(String[] args) {
        EvaluationRequest request = new EvaluationRequest("How long do I have to return an item?",
                List.of(new Document("Returns: unused items can be returned within 30 days of delivery.")),
                "You can return unused items within 30 days of delivery.");

        for (String reply : List.of("YES", "yes", "  YES  ", "YES.", "Yes, the claim is supported.")) {
            ChatModel fixed = prompt -> new ChatResponse(List.of(new Generation(new AssistantMessage(reply))));
            ChatClient.Builder judge = ChatClient.builder(fixed);
            boolean rel = RelevancyEvaluator.builder().chatClientBuilder(judge).build().evaluate(request).isPass();
            boolean fact = FactCheckingEvaluator.builder(judge).build().evaluate(request).isPass();
            System.out.printf("judge replies %-32s relevancy=%s  facts=%s%n", "\"" + reply + "\"",
                    rel ? "PASS" : "FAIL", fact ? "PASS" : "FAIL");
        }
    }
}
