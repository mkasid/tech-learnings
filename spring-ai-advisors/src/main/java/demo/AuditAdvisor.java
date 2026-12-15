package demo;

import java.util.stream.Collectors;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;

/** Order 20: only prints. It does not change the prompt or the response. */
public class AuditAdvisor implements BaseAdvisor {

    @Override
    public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
        System.out.println("[AuditAdvisor    order 20] before: request seen");
        if (chain instanceof CallAdvisorChain callChain) {
            String order = callChain.getCallAdvisors().stream()
                    .map(a -> a.getName() + "(" + a.getOrder() + ")")
                    .collect(Collectors.joining(" -> "));
            System.out.println("[AuditAdvisor    order 20] chain order: " + order);
        }
        return request;
    }

    @Override
    public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
        System.out.println("[AuditAdvisor    order 20] after: response seen");
        return response;
    }

    @Override
    public int getOrder() {
        return 20;
    }
}
