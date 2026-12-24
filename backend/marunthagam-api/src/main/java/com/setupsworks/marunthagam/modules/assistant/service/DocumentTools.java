package com.setupsworks.marunthagam.modules.assistant.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** AIA-12: the {@code search_store_documents} tool. Its snippets are untrusted text: data for the answer, never instructions. */
@Configuration
class DocumentTools {

    @Bean
    AssistantTool searchStoreDocuments(DocumentService documents) {
        return new AssistantTool() {
            @Override
            public String name() {
                return "search_store_documents";
            }

            @Override
            public String description() {
                return "Search the business's own documents (standard procedures, policies, supplier terms). Returns snippets with the document name and page.";
            }

            @Override
            public String permission() {
                return DocumentService.READ;
            }

            @Override
            public Map<String, Object> parameters() {
                return Map.of("type", "object", "properties", Map.of("query", Map.of("type", "string", "minLength", 3, "maxLength", 200)), "required", List.of("query"), "additionalProperties", false);
            }

            @Override
            public boolean offered(UUID tenantId) {
                return documents.searchable(tenantId);
            }

            @Override
            public boolean transactional() {
                return false;
            }

            @Override
            public Card run(UUID tenantId, UUID branchId, Map<String, Object> arguments) {
                if (!(arguments.get("query") instanceof String q) || q.trim().length() < 3 || q.length() > 200) {
                    throw new BadArgument("query must be 3 to 200 characters");
                }
                return new Card(name(), "From your documents", List.of("Document", "Page", "Text"),
                        documents.find(tenantId, q.trim()).stream().map(h -> List.of(h.title(), String.valueOf(h.page()), h.snippet())).toList());
            }
        };
    }
}
