package vn.edu.tmdt.ai.repository;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.domain.KnowledgeDocument;

@Repository
public class KnowledgeDocumentRepository {

    private static final String COLUMNS = "id, slug, title, content, tags, active, created_at, updated_at";

    private final DatabaseClient db;

    public KnowledgeDocumentRepository(DatabaseClient db) {
        this.db = db;
    }

    public Flux<KnowledgeDocument> findAll() {
        return db.sql("SELECT " + COLUMNS + " FROM knowledge_documents ORDER BY id")
                .map((row, meta) -> map(row))
                .all();
    }

    public Flux<KnowledgeDocument> findActive() {
        return db.sql("SELECT " + COLUMNS + " FROM knowledge_documents WHERE active = TRUE ORDER BY id")
                .map((row, meta) -> map(row))
                .all();
    }

    public Mono<KnowledgeDocument> findById(Long id) {
        return db.sql("SELECT " + COLUMNS + " FROM knowledge_documents WHERE id = :id")
                .bind("id", id)
                .map((row, meta) -> map(row))
                .one();
    }

    public Mono<Long> count() {
        return db.sql("SELECT count(*) AS total FROM knowledge_documents")
                .map((row, meta) -> row.get("total", Long.class))
                .one();
    }

    /** True when another document (not {@code exceptId}) already uses the slug. */
    public Mono<Boolean> slugExists(String slug, Long exceptId) {
        return db.sql("SELECT count(*) AS total FROM knowledge_documents WHERE slug = :slug AND id <> :id")
                .bind("slug", slug)
                .bind("id", exceptId == null ? -1L : exceptId)
                .map((row, meta) -> row.get("total", Long.class) > 0)
                .one();
    }

    public Mono<KnowledgeDocument> insert(String slug, String title, String content, List<String> tags,
                                          boolean active) {
        OffsetDateTime now = OffsetDateTime.now();
        return db.sql("""
                        INSERT INTO knowledge_documents (slug, title, content, tags, active, created_at, updated_at)
                        VALUES (:slug, :title, :content, :tags, :active, :now, :now)
                        RETURNING %s
                        """.formatted(COLUMNS))
                .bind("slug", slug)
                .bind("title", title)
                .bind("content", content)
                .bind("tags", joinTags(tags))
                .bind("active", active)
                .bind("now", now)
                .map((row, meta) -> map(row))
                .one();
    }

    /** Updates the document; completes empty when the id does not exist. */
    public Mono<KnowledgeDocument> update(Long id, String slug, String title, String content,
                                          List<String> tags, boolean active) {
        return db.sql("""
                        UPDATE knowledge_documents
                        SET slug = :slug, title = :title, content = :content, tags = :tags,
                            active = :active, updated_at = :now
                        WHERE id = :id
                        RETURNING %s
                        """.formatted(COLUMNS))
                .bind("id", id)
                .bind("slug", slug)
                .bind("title", title)
                .bind("content", content)
                .bind("tags", joinTags(tags))
                .bind("active", active)
                .bind("now", OffsetDateTime.now())
                .map((row, meta) -> map(row))
                .one();
    }

    /** Returns the number of deleted rows. */
    public Mono<Long> delete(Long id) {
        return db.sql("DELETE FROM knowledge_documents WHERE id = :id")
                .bind("id", id)
                .fetch()
                .rowsUpdated();
    }

    private static KnowledgeDocument map(io.r2dbc.spi.Readable row) {
        Boolean active = row.get("active", Boolean.class);
        return new KnowledgeDocument(
                row.get("id", Long.class),
                row.get("slug", String.class),
                row.get("title", String.class),
                row.get("content", String.class),
                splitTags(row.get("tags", String.class)),
                active == null || active,
                row.get("created_at", OffsetDateTime.class),
                row.get("updated_at", OffsetDateTime.class));
    }

    private static String joinTags(List<String> tags) {
        return tags == null ? "" : String.join(",", tags);
    }

    private static List<String> splitTags(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(tag -> !tag.isBlank())
                .toList();
    }
}
