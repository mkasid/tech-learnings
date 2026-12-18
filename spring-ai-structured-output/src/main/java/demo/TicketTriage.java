package demo;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** The "form" the model must fill in. Spring AI builds the JSON schema from this record. */
public record TicketTriage(
        @JsonPropertyDescription("Which team should handle the ticket")
        Category category,

        @JsonPropertyDescription("Urgency from 1 (low) to 5 (drop everything)")
        int priority,

        @JsonPropertyDescription("One plain sentence a support agent can read in two seconds")
        String summary,

        @JsonPropertyDescription("Short lowercase keywords")
        List<String> tags) {

    public enum Category { BILLING, OUTAGE, ACCOUNT, OTHER }
}
