package demo;

import org.springframework.ai.chat.client.ChatClient;

public class Main {

    public static void main(String[] args) {
        ChatClient chatClient = ChatClient.builder(new StubChatModel())
                // Registered on purpose in the "wrong" order: Audit (20) first, Context (10) second.
                .defaultAdvisors(new AuditAdvisor(), new ContextAdvisor())
                .build();

        System.out.println("Java " + System.getProperty("java.version"));
        System.out.println("User asks: Why was my card declined?");
        System.out.println();

        String answer = chatClient.prompt()
                .user("Why was my card declined?")
                .call()
                .content();

        System.out.println();
        System.out.println("Final answer: " + answer);
    }
}
