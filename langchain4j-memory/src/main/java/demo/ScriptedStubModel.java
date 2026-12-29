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
