package com.setupsworks.marunthagam.modules.assistant.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.modules.integrations.api.EmbeddingClient;
import com.setupsworks.marunthagam.modules.integrations.api.LlmClient;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AIA-12: add, rename, remove and search the business's documents. Only redacted text is stored or sent; the file itself is not kept, so
 * removing a document removes everything of it. Searching by meaning uses the embedding provider when one is set up, else by words.
 * Document text is untrusted: it is only ever a tool result, never an instruction.
 */
@Service
@EnableConfigurationProperties(DocumentProperties.class)
public class DocumentService {

    public static final String MANAGE = "assistant.documents.manage";
    public static final String READ = "assistant.documents.read";

    @Schema(name = "AssistantDocument")
    public record Document(String id, String title, String fileName, int pages, int pieces, boolean meaningSearch, String addedBy, Instant addedAt, long version) {
    }

    @Schema(name = "AssistantDocuments")
    public record Library(boolean assistantEnabled, boolean searchEnabled, boolean meaningSearchReady, long maxBytes, int maxDocuments, List<Document> items) {
    }

    @Schema(name = "AssistantDocumentHit")
    public record Hit(String documentId, String title, int page, String snippet) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AssistantSettingsService settings;
    private final EmbeddingClient embeddings;
    private final DocumentProperties properties;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final TransactionTemplate readTx;

    DocumentService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, AssistantSettingsService settings, EmbeddingClient embeddings,
            DocumentProperties properties, Clock clock, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.settings = settings;
        this.embeddings = embeddings;
        this.properties = properties;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
        this.readTx = new TransactionTemplate(transactions);
        this.readTx.setReadOnly(true);
    }

    /** Whether the business has the assistant on and allowed its documents to be searched. */
    boolean searchable(UUID tenantId) {
        return settings.policy(tenantId).enabled() && Boolean.TRUE.equals(jdbc.query("select documents_enabled from ai_setting where tenant_id = ?",
                (rs, i) -> rs.getBoolean(1), tenantId).stream().findFirst().orElse(false));
    }

    public Library library() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return readTx.execute(s -> new Library(settings.policy(tenantId).enabled(), searchable(tenantId), embeddings.available(), properties.maxBytes(),
                properties.maxDocuments(), list(tenantId, null)));
    }

    /** The owner's switch for sending document text to the provider and searching it. Off until turned on. */
    public Library setSearch(boolean enabled) {
        permissions.require(AssistantSettingsService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        tx.executeWithoutResult(s -> {
            if (!settings.policy(tenantId).enabled()) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "ASSISTANT_DISABLED", "Switch the assistant on first, under Assistant settings.");
            }
            boolean was = searchable(tenantId);
            jdbc.update("update ai_setting set documents_enabled = ?, updated_at = ?, updated_by = ? where tenant_id = ?", enabled, Timestamp.from(clock.instant()),
                    TenantContext.userId().orElseThrow(), tenantId);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ASSISTANT_SETTING, tenantId, "Document search " + (was ? "on" : "off") + " -> " + (enabled ? "on" : "off")));
        });
        return library();
    }

    public Document add(String title, String fileName, byte[] bytes) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID user = TenantContext.userId().orElseThrow();
        if (bytes == null || bytes.length == 0) {
            throw invalid("file", "Choose a file to upload.");
        }
        if (bytes.length > properties.maxBytes()) {
            throw invalid("file", "The file is larger than " + properties.maxBytes() / 1_048_576 + " MB.");
        }
        String name = fileName == null || fileName.isBlank() ? "document" : fileName.replaceAll("[\\p{Cntrl}]", " ").trim();
        name = name.length() > 200 ? name.substring(0, 200) : name;
        String chosen = title(title == null || title.isBlank() ? name.replaceFirst("\\.[A-Za-z0-9]{1,5}$", "") : title);
        String hash = hash(bytes);
        readTx.executeWithoutResult(s -> requireRoom(tenantId, hash));

        List<DocumentText.Piece> pieces;
        int pages;
        try {
            List<String> read = DocumentText.pages(bytes, properties.maxPages());
            pages = read.size();
            // Personal details are removed before the text is stored or sent anywhere.
            pieces = DocumentText.pieces(read.stream().map(p -> Redactor.redact(p, List.of())).toList(), properties.chunkChars(), properties.chunkOverlap());
        } catch (DocumentText.Unreadable e) {
            throw invalid("file", e.getMessage());
        }
        if (pieces.isEmpty()) {
            throw invalid("file", "No text could be read from the file. A scanned picture can't be searched.");
        }
        // Outside any transaction: the provider call must not hold a database connection.
        List<float[]> vectors = null;
        if (embeddings.available()) {
            try {
                vectors = embeddings.embed(pieces.stream().map(DocumentText.Piece::text).toList());
            } catch (LlmClient.LlmUnavailableException e) {
                throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "ASSISTANT_PROVIDER_UNAVAILABLE", "The document couldn't be prepared for search. Try again in a while.");
            }
        }
        List<float[]> ready = vectors;
        UUID id = UUID.randomUUID();
        int count = pages;
        String file = name;
        return tx.execute(s -> {
            jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", "assistant-docs:" + tenantId);
            requireRoom(tenantId, hash);
            Timestamp now = Timestamp.from(clock.instant());
            jdbc.update("""
                    insert into ai_document (id, tenant_id, title, file_name, content_hash, pages, chunks, embedding_model, created_at, created_by, updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    id, tenantId, chosen, file, hash, count, pieces.size(), ready == null ? null : embeddings.model(), now, user, now, user);
            List<Object[]> rows = new ArrayList<>();
            for (int i = 0; i < pieces.size(); i++) {
                rows.add(new Object[] { UUID.randomUUID(), tenantId, id, pieces.get(i).page(), i, pieces.get(i).text(), ready == null ? null : array(ready.get(i)) });
            }
            jdbc.batchUpdate("insert into ai_document_chunk (id, tenant_id, document_id, page, seq, body, embedding) values (?, ?, ?, ?, ?, ?, cast(? as real[]))", rows);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ASSISTANT_DOCUMENT, id, "Added " + chosen + " (" + file + ", " + count + " pages)"));
            return list(tenantId, id).getFirst();
        });
    }

    public Document rename(UUID id, String title, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String chosen = title(title);
        return tx.execute(s -> {
            Document before = list(tenantId, id).stream().findFirst().orElseThrow(DocumentService::notFound);
            if (jdbc.update("update ai_document set title = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                    chosen, Timestamp.from(clock.instant()), TenantContext.userId().orElseThrow(), tenantId, id, version) == 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "ASSISTANT_DOCUMENT_CHANGED", "Someone else changed this document. Reload and try again.");
            }
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ASSISTANT_DOCUMENT, id, "Renamed " + before.title() + " to " + chosen));
            return list(tenantId, id).getFirst();
        });
    }

    public void remove(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        tx.executeWithoutResult(s -> {
            Document before = list(tenantId, id).stream().findFirst().orElseThrow(DocumentService::notFound);
            jdbc.update("delete from ai_document where tenant_id = ? and id = ?", tenantId, id);
            audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.ASSISTANT_DOCUMENT, id, "Removed " + before.title() + " (" + before.fileName() + ")"));
        });
    }

    /** The person's own try-out of what the assistant would find. */
    public List<Hit> search(String query) {
        permissions.require(READ);
        UUID tenantId = TenantContext.requireTenantId();
        String q = query == null ? "" : query.trim();
        if (q.length() < 3 || q.length() > 200) {
            throw invalid("query", "Search with 3 to 200 characters.");
        }
        if (!Boolean.TRUE.equals(readTx.execute(s -> searchable(tenantId)))) {
            throw off();
        }
        return find(tenantId, Redactor.redact(q, List.of()));
    }

    /** The best pieces for a question, by meaning first and by words when there is nothing to compare. */
    List<Hit> find(UUID tenantId, String query) {
        float[] vector = null;
        if (embeddings.available()) {
            try {
                vector = embeddings.embed(List.of(query)).getFirst();
            } catch (LlmClient.LlmUnavailableException e) {
                vector = null;
            }
        }
        float[] asked = vector;
        return readTx.execute(s -> {
            if (asked != null) {
                List<Hit> near = hits("""
                        select d.id, d.title, c.page, c.body from ai_document_chunk c join ai_document d on d.id = c.document_id and d.tenant_id = c.tenant_id,
                               lateral (select ai_cosine(c.embedding, cast(? as real[])) as score) x
                         where c.tenant_id = ? and d.embedding_model = ? and x.score >= ? order by x.score desc, c.seq limit ?""",
                        array(asked), tenantId, embeddings.model(), properties.minSimilarity(), properties.results());
                if (!near.isEmpty()) {
                    return near;
                }
            }
            String words = String.join(" | ", java.util.Arrays.stream(query.split("[^\\p{L}\\p{N}]+")).filter(w -> w.length() >= 3).limit(20).toList());
            if (words.isEmpty()) {
                return List.<Hit>of();
            }
            return hits("""
                    select d.id, d.title, c.page, c.body from ai_document_chunk c join ai_document d on d.id = c.document_id and d.tenant_id = c.tenant_id
                     where c.tenant_id = ? and c.words @@ to_tsquery('english', ?) order by ts_rank(c.words, to_tsquery('english', ?)) desc, c.seq limit ?""",
                    tenantId, words, words, properties.results());
        });
    }

    private List<Hit> hits(String sql, Object... arguments) {
        return jdbc.query(sql, (rs, i) -> {
            String body = rs.getString(4);
            return new Hit(rs.getString(1), rs.getString(2), rs.getInt(3), body.length() > properties.snippetChars() ? body.substring(0, properties.snippetChars()) : body);
        }, arguments);
    }

    private List<Document> list(UUID tenantId, UUID only) {
        return jdbc.query("""
                select d.id, d.title, d.file_name, d.pages, d.chunks, d.embedding_model, u.full_name, d.created_at, d.version
                  from ai_document d left join app_user u on u.id = d.created_by and u.tenant_id = d.tenant_id
                 where d.tenant_id = ? and (cast(? as uuid) is null or d.id = cast(? as uuid)) order by d.created_at desc""",
                (rs, i) -> new Document(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5),
                        rs.getString(6) != null && embeddings.available() && rs.getString(6).equals(embeddings.model()), rs.getString(7), rs.getTimestamp(8).toInstant(), rs.getLong(9)),
                tenantId, only, only);
    }

    private void requireRoom(UUID tenantId, String hash) {
        if (!searchable(tenantId)) {
            throw off();
        }
        if (jdbc.queryForObject("select count(*) from ai_document where tenant_id = ? and content_hash = ?", Long.class, tenantId, hash) > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ASSISTANT_DOCUMENT_DUPLICATE", "This file has already been added.");
        }
        if (jdbc.queryForObject("select count(*) from ai_document where tenant_id = ?", Long.class, tenantId) >= properties.maxDocuments()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ASSISTANT_DOCUMENT_LIMIT", "You can keep up to " + properties.maxDocuments() + " documents. Remove one first.");
        }
    }

    private static String title(String title) {
        String t = title == null ? "" : title.trim();
        if (t.isEmpty() || t.length() > 120) {
            throw invalid("title", "Give a title of 1 to 120 characters.");
        }
        return t;
    }

    private static String array(float[] v) {
        StringBuilder out = new StringBuilder("{");
        for (int i = 0; i < v.length; i++) {
            out.append(i == 0 ? "" : ",").append(v[i]);
        }
        return out.append('}').toString();
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MarunthagamException off() {
        return new MarunthagamException(HttpStatus.CONFLICT, "ASSISTANT_DOCUMENTS_OFF", "Document search is off. The business owner can switch it on.");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "ASSISTANT_DOCUMENT_NOT_FOUND", "We couldn’t find that document.");
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ASSISTANT_DOCUMENT_INVALID", message).setProperty("field", field);
    }
}
