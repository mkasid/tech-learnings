package demo;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;

public class TriageDemo {

    static final String TICKET = """
            Hi, I was charged twice for my March invoice and now my card is over its limit.
            Please refund the duplicate charge today. Thanks, Priya""";

    public static void main(String[] args) {
        ScriptedStubModel stub = new ScriptedStubModel();
        ChatClient chatClient = ChatClient.create(stub);

        // Run A: the letter. A plain paragraph comes back.
        System.out.println("=== RUN A: .content() returns a paragraph ===");
        stub.script("This looks like a billing problem. The customer was charged twice for one invoice "
                + "and wants the duplicate refunded today, so I would treat it as fairly urgent.");
        String letter = chatClient.prompt().user(TICKET).call().content();
        System.out.println("Your code gets a String: " + letter);
        System.out.println("Typed fields to branch on: none");

        // Run B: the form, with the window check switched on.
        System.out.println();
        System.out.println("=== RUN B: .entity(TicketTriage.class) with validateSchema() ===");
        stub.script(
                // first reply: priority written as a word, summary missing
                "{\"category\": \"BILLING\", \"priority\": \"high\", \"tags\": [\"refund\"]}",
                // second reply: correct shape
                "{\"category\": \"BILLING\", \"priority\": 4, \"summary\": \"Customer was charged twice for the "
                        + "March invoice and wants the duplicate refunded.\", \"tags\": [\"refund\", \"duplicate-charge\"]}");
        TicketTriage triage = chatClient.prompt()
                .user("Triage this support ticket:\n" + TICKET)
                .call()
                .entity(TicketTriage.class, spec -> spec.validateSchema());
        System.out.println("Typed record: " + triage);
        System.out.println("Model calls: " + stub.calls());
        System.out.println("Routing: " + route(triage));

        // Run C: the printed form. What actually goes into the prompt.
        System.out.println();
        System.out.println("=== RUN C: what BeanOutputConverter adds to the prompt ===");
        String format = new BeanOutputConverter<>(TicketTriage.class).getFormat();
        System.out.println(format);

        // Run D: right shape, wrong value.
        System.out.println();
        System.out.println("=== RUN D: schema-valid reply with priority 99 ===");
        stub.script("{\"category\": \"BILLING\", \"priority\": 99, \"summary\": \"Customer was charged twice "
                + "and wants a refund.\", \"tags\": [\"refund\"]}");
        TicketTriage odd = chatClient.prompt()
                .user("Triage this support ticket:\n" + TICKET)
                .call()
                .entity(TicketTriage.class, spec -> spec.validateSchema());
        System.out.println("Typed record: " + odd);
        System.out.println("Model calls: " + stub.calls() + " (the schema check passed)");
        System.out.println("Business check: " + check(odd));
    }

    /** The filing rule: the office routes by the boxes, never by reading the letter. */
    static String route(TicketTriage t) {
        String queue = switch (t.category()) {
            case BILLING -> "billing-team";
            case OUTAGE -> "on-call-engineer";
            case ACCOUNT -> "account-desk";
            case OTHER -> "general-inbox";
        };
        return t.priority() >= 4 ? queue + " (urgent, answer within the hour)" : queue;
    }

    /** Shape is not truth: the schema allows any int, our rule does not. */
    static String check(TicketTriage t) {
        if (t.priority() < 1 || t.priority() > 5) {
            return "REJECTED, priority " + t.priority() + " is outside 1 to 5. Sent to a person for review.";
        }
        return "ok, routed to " + route(t);
    }
}
