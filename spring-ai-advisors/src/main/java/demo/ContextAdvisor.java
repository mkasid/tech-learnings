package demo;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;

/** Order 10: adds a context line the user never typed, before the model sees the prompt. */
public class ContextAdvisor implements BaseAdvisor {

    @Override
    public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
        System.out.println("[ContextAdvisor  order 10] before: adding account context");
        return request.mutate()
                .prompt(request.prompt().augmentSystemMessage("Account tier: gold. Answer for a support agent."))
                .build();
    }

    @Override
    public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
        System.out.println("[ContextAdvisor  order 10] after: response passes back unchanged");
        return response;
    }

    @Override
    public int getOrder() {
        return 10;
    }
}
