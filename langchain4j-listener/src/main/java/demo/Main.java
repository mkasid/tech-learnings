package demo;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;

import java.util.List;

public class Main {

    static final String MODEL = System.getenv().getOrDefault("GEMINI_CHAT_MODEL", "gemini-3.5-flash-lite");

    static ChatModel build(String apiKey, String modelName, List<ChatModelListener> listeners) {
        return GoogleAiGeminiChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(0.0)
                .maxOutputTokens(120)
                .maxRetries(0)
                .listeners(listeners)
                .build();
    }

    public static void main(String[] args) {
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("Set GEMINI_API_KEY first.");
            System.exit(1);
        }
        String version = System.getProperty("langchain4j.version", "1.26.0");
        MeterListener meter = new MeterListener();
        ChatModel model = build(apiKey, MODEL, List.of(meter));

        System.out.println("Model: " + MODEL + "   LangChain4j: " + version);

        String[] questions = {
            "Summarize in one sentence: a meter records how much electricity a house used, not what happened inside.",
            "List three things a team might track about a chat assistant, as a short bullet list.",
            "Rewrite in one line, more politely: Send me the report now."
        };
        StringBuilder appOutput = new StringBuilder();
        for (String q : questions) {
            appOutput.append("  - ").append(model.chat(q).replace("\n", "\n    ")).append("\n");
        }
        try {
            build(apiKey, "not-a-real-model", List.of(meter)).chat("Say hello.");
        } catch (RuntimeException e) {
            // the listener already counted it; the app just carries on
        }

        System.out.println("\n== What the listener recorded ==");
        int n = 1;
        long slowest = -1; int slowestN = 0, ok = 0, failed = 0, totIn = 0, totOut = 0;
        for (MeterListener.Call c : meter.calls()) {
            if (c.errorType() == null) {
                System.out.printf("call %d  %5d ms  in=%d  out=%d  finish=%s%n", n, c.millis(), c.inTokens(), c.outTokens(), c.finishReason());
                ok++; totIn += c.inTokens(); totOut += c.outTokens();
            } else {
                System.out.printf("call %d  %5d ms  error=%s%n", n, c.millis(), c.errorType());
                failed++;
            }
            if (c.millis() > slowest) { slowest = c.millis(); slowestN = n; }
            n++;
        }
        System.out.println("\n== Summary ==");
        System.out.println("requests=" + meter.requests() + "  successes=" + ok + "  failures=" + failed);
        System.out.println("input tokens=" + totIn + "  output tokens=" + totOut);
        System.out.println("slowest call: #" + slowestN + " (" + slowest + " ms)");

        System.out.println("\n== Application output (what the user sees, not recorded) ==");
        System.out.print(appOutput);
    }
}
