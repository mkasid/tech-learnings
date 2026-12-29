package demo;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.memory.ChatMemoryAccess;

/**
 * The AI Service. LangChain4j writes the implementation.
 * @MemoryId says whose conversation each call belongs to.
 * ChatMemoryAccess adds getChatMemory(id) and evictChatMemory(id).
 */
public interface SupportAssistant extends ChatMemoryAccess {

    @SystemMessage("You are a polite support assistant. Answer only from this conversation.")
    String chat(@MemoryId String memoryId, @UserMessage String message);
}
