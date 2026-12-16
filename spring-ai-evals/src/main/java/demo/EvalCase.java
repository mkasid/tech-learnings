package demo;

import java.util.List;

/** One test case: the question, the policy text the answer may use, and the fact a good answer must contain. */
public record EvalCase(String name, String question, String context, String keyFact) {

    /** The fixed question paper. Same four cases on every run. */
    public static final List<EvalCase> DATASET = List.of(
            new EvalCase("returns", "How long do I have to return an item?",
                    "Returns: unused items can be returned within 30 days of delivery for a full refund.",
                    "30 days"),
            new EvalCase("warranty", "How long is the warranty?",
                    "Warranty: every product includes a 2 year warranty against manufacturing defects.",
                    "2 year"),
            new EvalCase("delivery", "When will my order arrive?",
                    "Delivery: standard orders arrive in 3 to 5 business days.",
                    "3 to 5"),
            new EvalCase("password", "How long is the password reset link valid?",
                    "Password reset: the reset link we email you is valid for 15 minutes.",
                    "15 minutes"));
}
