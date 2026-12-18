package demo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * A fake model on purpose: no provider, no API key, no network.
 * It returns canned replies in order, counts how often it was called,
 * and prints the end of the prompt it received so you can see what Spring AI sent.
 */
public class ScriptedStubModel implements ChatModel {

    private final Deque<String> replies = new ArrayDeque<>();
    private int calls;

    public ScriptedStubModel script(String... cannedReplies) {
        replies.clear();
        replies.addAll(List.of(cannedReplies));
        calls = 0;
        return this;
    }

    public int calls() {
        return calls;
    }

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

    private static String firstLine(String text, int max) {
        String line = text.split("\\R", 2)[0].trim();
        return line.length() <= max ? line : line.substring(0, max) + "...";
    }
}
