package demo;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A SCRIPTED STAND-IN for a real chat model, so the demo runs the same way every time
 * with no API key. It follows a fixed script; it does not decide anything.
 * A real model chooses the tool and the arguments itself, and can get them wrong.
 *
 * Call 1 (no tool result yet): ask for findBooking with the reference found in the question.
 * Call 2 (a tool result is in the messages): write the final answer from that result only.
 */
public class ScriptedStubModel implements ChatModel {

    private static final Pattern REF = Pattern.compile("BK-\\w+");

    @Override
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

    private static String finalAnswer(String toolResult) {
        if (toolResult.startsWith("No booking found") || toolResult.startsWith("Invalid")) {
            return toolResult + ". I can't see a status for it, so please check the reference.";
        }
        return "Your booking is " + toolResult + ".";
    }

    private static ChatResponse reply(AiMessage message) {
        return ChatResponse.builder().aiMessage(message).build();
    }
}
