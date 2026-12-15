package demo;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;

/** Step 2: a built-in guard advisor in front of the same chain. It can answer without calling the model. */
public class GuardDemo {

    public static void main(String[] args) {
        SafeGuardAdvisor guard = SafeGuardAdvisor.builder()
                .sensitiveWords(List.of("password"))
                .failureResponse("I can't help with passwords. Please use the reset page.")
                .order(5)
                .build();

        ChatClient chatClient = ChatClient.builder(new StubChatModel())
                .defaultAdvisors(new AuditAdvisor(), new ContextAdvisor(), guard)
                .build();

        for (String question : List.of("What is my password?", "Why was my card declined?")) {
            System.out.println("User asks: " + question);
            String answer = chatClient.prompt().user(question).call().content();
            System.out.println("Final answer: " + answer);
            System.out.println();
        }
    }
}
