package demo;

import dev.langchain4j.service.AiServices;

/**
 * Wires the AI Service with the scripted stand-in model and the booking tool,
 * then asks two questions: a known reference and an unknown one.
 */
public class BookingDemo {

    public static void main(String[] args) {
        Assistant assistant = AiServices.builder(Assistant.class)
                .chatModel(new ScriptedStubModel())
                .tools(new BookingTools())
                .build();

        ask(assistant, "What is the status of booking BK-1042?");
        ask(assistant, "What is the status of booking BK-9999?");
    }

    private static void ask(Assistant assistant, String question) {
        System.out.println("CUSTOMER ASKED:       " + question);
        String answer = assistant.chat(question);
        System.out.println("FINAL ANSWER:         " + answer);
        System.out.println();
    }
}
