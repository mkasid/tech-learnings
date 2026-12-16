package demo;

import java.util.Map;

/**
 * Stands in for the support assistant. No real model: the answers are canned per prompt version.
 * Version A is the current prompt. Version B is a "friendlier" prompt change that quietly invents numbers.
 */
public class CannedAssistant {

    private static final Map<String, String> VERSION_A = Map.of(
            "returns", "You can return unused items within 30 days of delivery for a full refund.",
            "warranty", "Every product comes with a 2 year warranty against manufacturing defects.",
            "delivery", "Standard orders arrive in 3 to 5 business days.",
            "password", "The reset link we email you works for 15 minutes.");

    private static final Map<String, String> VERSION_B = Map.of(
            "returns", "No rush at all! You have 90 days to send anything back.",
            "warranty", "Relax, everything we sell is covered by a 10 year warranty.",
            "delivery", "Great news, most orders arrive in 1 to 2 days!",
            "password", "Happy to help! Just use the link we email you within 15 minutes.");

    private final String version;

    public CannedAssistant(String version) {
        this.version = version;
    }

    public String answer(EvalCase c) {
        return ("A".equals(version) ? VERSION_A : VERSION_B).get(c.name());
    }
}
