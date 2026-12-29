package demo;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.service.AiServices;

public class MemoryDemo {

    public static void main(String[] args) {
        SupportAssistant assistant = AiServices.builder(SupportAssistant.class)
                .chatModel(new ScriptedStubModel())
                // One notebook per memory id, each keeping only the 6 most recent messages
                .chatMemoryProvider(memoryId -> MessageWindowChatMemory.withMaxMessages(6))
                .build();

        System.out.println("== Part 1: two customers, interleaved ==");
        ask(assistant, "alice", "My name is Alice and my order is A-100.");
        ask(assistant, "bob", "My name is Bob and my order is B-200.");
        ask(assistant, "alice", "What is my name and order?");
        ask(assistant, "bob", "What is my name and order?");

        System.out.println();
        System.out.println("== Part 2: six more exchanges for Alice ==");
        String[] topics = {
                "When will my parcel arrive?",
                "How do returns work?",
                "Is there a warranty?",
                "Is the packaging recyclable?",
                "Can I get an invoice?",
                "Do you offer gift wrap?"
        };
        for (String topic : topics) {
            ask(assistant, "alice", topic);
        }
        ask(assistant, "alice", "What is my name and order?");

        System.out.println();
        printMemory(assistant, "alice");
        System.out.println();
        printMemory(assistant, "bob");
    }

    private static void ask(SupportAssistant assistant, String id, String message) {
        System.out.println(id + " > " + message);
        String answer = assistant.chat(id, message);
        System.out.println("  assistant > " + answer);
    }

    private static void printMemory(SupportAssistant assistant, String id) {
        var messages = assistant.getChatMemory(id).messages();
        System.out.println("== Memory for " + id + " (" + messages.size() + " messages) ==");
        for (ChatMessage message : messages) {
            System.out.println("  " + label(message) + " | " + text(message));
        }
    }

    private static String label(ChatMessage message) {
        return String.format("%-6s", message.type());
    }

    private static String text(ChatMessage message) {
        if (message instanceof SystemMessage s) return s.text();
        if (message instanceof UserMessage u) return u.singleText();
        if (message instanceof AiMessage a) return a.text();
        return message.toString();
    }
}
