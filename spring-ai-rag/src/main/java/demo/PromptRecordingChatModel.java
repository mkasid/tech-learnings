package demo;

import java.util.List;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

/** Passes every call to the real model and keeps the last user message, so the demo can print it. */
public class PromptRecordingChatModel implements ChatModel {

    private final ChatModel delegate;
    private String lastPrompt = "";

    public PromptRecordingChatModel(ChatModel delegate) {
        this.delegate = delegate;
    }

    public String lastPrompt() {
        return lastPrompt;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        lastPrompt = messages.get(messages.size() - 1).getText();
        return delegate.call(prompt);
    }

    @Override
    public ChatOptions getOptions() {
        return delegate.getOptions();
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return delegate.getDefaultOptions();
    }
}
