package vn.edu.tmdt.ai.domain;

import java.time.OffsetDateTime;
import java.util.List;

/** Admin-managed policy/FAQ document that is indexed as POLICY knowledge. */
public record KnowledgeDocument(
        Long id,
        String slug,
        String title,
        String content,
        List<String> tags,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
