package com.setupsworks.marunthagam.modules.integrations.api;

import java.util.List;
import java.util.Map;

/** AIA-03: the one shared language model, behind a provider-neutral port. Callers send only what may leave Marunthagam. */
public interface LlmClient {

    /** False when no provider key is configured: the assistant then says it isn't available. */
    boolean available();

    String model();

    /** Throws {@link LlmUnavailableException} on a timeout, a provider error or a reply that can't be read. */
    Reply chat(List<Message> messages, List<Tool> tools);

    /** {@code role} is system, user, assistant or tool; a tool message carries the id of the call it answers. */
    record Message(String role, String content, String toolCallId, List<ToolCall> toolCalls) {

        public static Message of(String role, String content) {
            return new Message(role, content, null, List.of());
        }

        public static Message toolResult(String callId, String content) {
            return new Message("tool", content, callId, List.of());
        }

        public static Message calls(List<ToolCall> calls) {
            return new Message("assistant", null, null, calls);
        }
    }

    record Tool(String name, String description, Map<String, Object> parameters) {
    }

    record ToolCall(String id, String name, String arguments) {
    }

    record Reply(String content, List<ToolCall> toolCalls, int tokensIn, int tokensOut) {
    }

    class LlmUnavailableException extends RuntimeException {

        public LlmUnavailableException(String message) {
            super(message);
        }
    }
}
