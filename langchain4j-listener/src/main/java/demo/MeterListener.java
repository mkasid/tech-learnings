package demo;

import dev.langchain4j.model.chat.listener.ChatModelErrorContext;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelRequestContext;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import dev.langchain4j.model.output.TokenUsage;

import java.util.ArrayList;
import java.util.List;

/** Records facts about each model call, never the prompt or the reply. */
public class MeterListener implements ChatModelListener {

    public record Call(String model, long millis, int inTokens,
                       int outTokens, String finishReason, String errorType) {}

    private static final String START = "meter.start";
    private final List<Call> calls = new ArrayList<>();
    private int requests = 0;

    @Override
    public void onRequest(ChatModelRequestContext ctx) {
        requests++;
        ctx.attributes().put(START, System.nanoTime());
    }

    @Override
    public void onResponse(ChatModelResponseContext ctx) {
        long ms = elapsedMillis(ctx.attributes().get(START));
        var meta = ctx.chatResponse().metadata();
        TokenUsage usage = meta.tokenUsage();
        int in = count(usage == null ? null : usage.inputTokenCount());
        int out = count(usage == null ? null : usage.outputTokenCount());
        calls.add(new Call(meta.modelName(), ms, in, out,
                String.valueOf(meta.finishReason()), null));
    }

    @Override
    public void onError(ChatModelErrorContext ctx) {
        long ms = elapsedMillis(ctx.attributes().get(START));
        String model = ctx.chatRequest().parameters().modelName();
        calls.add(new Call(model, ms, 0, 0, null,
                ctx.error().getClass().getSimpleName()));
    }

    private static int count(Integer n) { return n == null ? 0 : n; }

    private static long elapsedMillis(Object start) {
        return (System.nanoTime() - (Long) start) / 1_000_000;
    }

    public List<Call> calls() { return calls; }
    public int requests() { return requests; }
}
