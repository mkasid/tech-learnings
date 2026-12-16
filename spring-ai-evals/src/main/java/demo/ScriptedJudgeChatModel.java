package demo;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * A scripted judge, not a real model. It reads the prompt an evaluator sends and applies ONE rule:
 *
 *   If the answer states a number that does not appear in the context, reply NO. Otherwise reply YES.
 *
 * The answer is the "Response:" section (RelevancyEvaluator) or the "Claim:" section (FactCheckingEvaluator).
 * The context is the "Context:" section or the "Document:" section. Nothing here knows about individual cases.
 * In a real project you swap this class for a real model, for example ChatClient.builder(openAiChatModel).
 */
public class ScriptedJudgeChatModel implements ChatModel {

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
    }

    private static Set<String> numbers(String s) {
        Set<String> found = new HashSet<>();
        Matcher m = NUMBER.matcher(s);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    private static String between(String text, String start, String end) {
        int from = text.indexOf(start) + start.length();
        int to = text.indexOf(end, from);
        return text.substring(from, to < 0 ? text.length() : to);
    }

    private static String after(String text, String start) {
        return text.substring(text.indexOf(start) + start.length());
    }
}
