package demo;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * The only tool the model is offered. It reads SAMPLE data from an in-memory map.
 * In a real app this method would call your booking system, with your own checks.
 */
public class BookingTools {

    private static final Pattern REF_FORMAT = Pattern.compile("BK-\\d{4}");

    // Sample data for the demo, not real bookings
    private static final Map<String, String> BOOKINGS = Map.of(
            "BK-1042", "CONFIRMED, Calgary to Vancouver, 14 Jan 2027, 2 passengers",
            "BK-1077", "CANCELLED by customer on 2 Dec 2026, refund issued");

    @Tool("Look up a booking by its reference number and return its status")
    public String findBooking(@P("The booking reference, for example BK-1042") String bookingRef) {
        String result;
        if (bookingRef == null || !REF_FORMAT.matcher(bookingRef.trim()).matches()) {
            result = "Invalid booking reference: " + bookingRef + ". Expected the format BK-1234.";
        } else {
            String status = BOOKINGS.get(bookingRef.trim());
            result = status != null ? status : "No booking found for reference " + bookingRef.trim();
        }
        System.out.println("JAVA TOOL RAN:        findBooking(\"" + bookingRef + "\")");
        System.out.println("                      returned \"" + result + "\"");
        return result;
    }
}
