package demo;

/**
 * The AI Service interface. LangChain4j builds the implementation at run time.
 */
public interface Assistant {

    String chat(String userMessage);
}
