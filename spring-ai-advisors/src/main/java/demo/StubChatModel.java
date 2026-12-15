package demo;

import java.util.List;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/** A fake model on purpose: no provider, no API key. It shows what reached it and returns a canned answer. */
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
