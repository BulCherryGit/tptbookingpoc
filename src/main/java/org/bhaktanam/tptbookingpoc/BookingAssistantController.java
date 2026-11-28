package org.bhaktanam.tptbookingpoc;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
public class BookingAssistantController {
    private static final int MAX_MESSAGE_LENGTH = 2_000;

    private final ObjectProvider<BookingAssistant.BookingAssistantService> assistantProvider;

    public BookingAssistantController(ObjectProvider<BookingAssistant.BookingAssistantService> assistantProvider) {
        this.assistantProvider = assistantProvider;
    }

    @PostMapping({"/api/public/assistant/chat", "/c/{slug}/api/public/assistant/chat"})
    public ChatResponse chat(@RequestBody ChatRequest request) {
        if (request == null || request.message() == null || request.message().isBlank() ||
                request.message().length() > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "message is required and must be 2,000 characters or fewer");
        }
        String conversationId = normalizeConversationId(request.conversationId());
        BookingAssistant.BookingAssistantService assistant = assistantProvider.getIfAvailable();
        if (assistant == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The AI assistant is disabled. Set AI_ENABLED=true and configure OPENAI_API_KEY.");
        }
        return new ChatResponse(conversationId, assistant.respond(conversationId, request.message().trim()));
    }

    private String normalizeConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return UUID.randomUUID().toString();
        }
        try {
            UUID parsed = UUID.fromString(conversationId);
            if (!parsed.toString().equalsIgnoreCase(conversationId)) {
                throw new IllegalArgumentException();
            }
            return parsed.toString();
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "conversationId must be a UUID");
        }
    }

    public record ChatRequest(String conversationId, String message) {
    }

    public record ChatResponse(String conversationId, String reply) {
    }
}
