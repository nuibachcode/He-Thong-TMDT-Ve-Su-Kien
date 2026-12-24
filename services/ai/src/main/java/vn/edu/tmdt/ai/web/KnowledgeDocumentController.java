package vn.edu.tmdt.ai.web;

import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.common.ApiException;
import vn.edu.tmdt.ai.common.ApiResponse;
import vn.edu.tmdt.ai.common.TextNormalizer;
import vn.edu.tmdt.ai.domain.KnowledgeDocument;
import vn.edu.tmdt.ai.ingest.IngestService;
import vn.edu.tmdt.ai.repository.KnowledgeDocumentRepository;

/** Admin-managed policy/FAQ documents. Every change triggers a reindex. */
@RestController
@RequestMapping("/api/ai/documents")
public class KnowledgeDocumentController {

    static final int MAX_TITLE = 300;
    static final int MAX_CONTENT = 20000;
    static final int MAX_TAGS = 10;
    static final int MAX_TAG_LENGTH = 50;
    private static final int MAX_SLUG = 120;

    private final KnowledgeDocumentRepository documents;
    private final IngestService ingest;

    public KnowledgeDocumentController(KnowledgeDocumentRepository documents, IngestService ingest) {
        this.documents = documents;
        this.ingest = ingest;
    }

    /** {@code active} defaults to true when omitted. */
    public record DocumentRequest(String title, String content, List<String> tags, Boolean active) {
    }

    @GetMapping
    public Mono<ApiResponse<List<KnowledgeDocument>>> list(
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return requireAdmin(role).then(Mono.defer(() -> documents.findAll().collectList()))
                .map(ApiResponse::ok);
    }

    @PostMapping
    public Mono<ApiResponse<KnowledgeDocument>> create(
            @RequestBody DocumentRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return requireAdmin(role).then(Mono.defer(() -> {
            Valid valid = validate(request);
            return uniqueSlug(valid.title(), null)
                    .flatMap(slug -> documents.insert(slug, valid.title(), valid.content(), valid.tags(),
                            valid.active()))
                    .onErrorMap(DataIntegrityViolationException.class,
                            ex -> ApiException.conflict("Tài liệu có slug trùng, vui lòng thử lại"))
                    .doOnSuccess(saved -> ingest.requestReindex())
                    .map(saved -> ApiResponse.ok("Đã thêm tài liệu", saved));
        }));
    }

    @PutMapping("/{id}")
    public Mono<ApiResponse<KnowledgeDocument>> update(
            @PathVariable Long id,
            @RequestBody DocumentRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return requireAdmin(role).then(Mono.defer(() -> {
            Valid valid = validate(request);
            return documents.findById(id)
                    .switchIfEmpty(Mono.error(ApiException.notFound("Không tìm thấy tài liệu")))
                    .flatMap(existing -> documents.update(id, existing.slug(), valid.title(), valid.content(),
                            valid.tags(), valid.active()))
                    .switchIfEmpty(Mono.error(ApiException.notFound("Không tìm thấy tài liệu")))
                    .doOnSuccess(saved -> ingest.requestReindex())
                    .map(saved -> ApiResponse.ok("Đã cập nhật tài liệu", saved));
        }));
    }

    @DeleteMapping("/{id}")
    public Mono<ApiResponse<String>> delete(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return requireAdmin(role).then(Mono.defer(() -> documents.delete(id)
                .flatMap(deleted -> {
                    if (deleted == 0) {
                        return Mono.<ApiResponse<String>>error(ApiException.notFound("Không tìm thấy tài liệu"));
                    }
                    ingest.requestReindex();
                    return Mono.just(ApiResponse.ok("Đã xóa tài liệu", "ok"));
                })));
    }

    private Mono<Void> requireAdmin(String role) {
        if (!"ADMIN".equals(role)) {
            return Mono.error(ApiException.forbidden("Chỉ ADMIN được quản lý tài liệu"));
        }
        return Mono.empty();
    }

    private Valid validate(DocumentRequest request) {
        if (request == null) {
            throw ApiException.badRequest("Thiếu dữ liệu tài liệu");
        }
        String title = request.title() == null ? "" : request.title().trim();
        String content = request.content() == null ? "" : request.content().trim();
        if (title.isEmpty()) {
            throw ApiException.badRequest("Tiêu đề không được để trống");
        }
        if (title.length() > MAX_TITLE) {
            throw ApiException.badRequest("Tiêu đề tối đa " + MAX_TITLE + " ký tự");
        }
        if (content.isEmpty()) {
            throw ApiException.badRequest("Nội dung không được để trống");
        }
        if (content.length() > MAX_CONTENT) {
            throw ApiException.badRequest("Nội dung tối đa " + MAX_CONTENT + " ký tự");
        }
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        if (request.tags() != null) {
            for (String tag : request.tags()) {
                // Tags are stored comma-joined, so a comma inside a tag would split it.
                String clean = tag == null ? "" : tag.replace(',', ' ').trim();
                if (!clean.isEmpty()) {
                    if (clean.length() > MAX_TAG_LENGTH) {
                        throw ApiException.badRequest("Mỗi từ khóa tối đa " + MAX_TAG_LENGTH + " ký tự");
                    }
                    tags.add(clean);
                }
            }
        }
        if (tags.size() > MAX_TAGS) {
            throw ApiException.badRequest("Tối đa " + MAX_TAGS + " từ khóa");
        }
        boolean active = request.active() == null || request.active();
        return new Valid(title, content, List.copyOf(tags), active);
    }

    /** Builds a slug from the title and appends -2, -3... until no other document uses it. */
    private Mono<String> uniqueSlug(String title, Long exceptId) {
        String base = slugify(title);
        return Mono.defer(() -> next(base, 1, exceptId));
    }

    private Mono<String> next(String base, int attempt, Long exceptId) {
        String suffix = attempt == 1 ? "" : "-" + attempt;
        String candidate = base.substring(0, Math.min(base.length(), MAX_SLUG - suffix.length())) + suffix;
        return documents.slugExists(candidate, exceptId).flatMap(exists -> {
            if (!exists) {
                return Mono.just(candidate);
            }
            if (attempt >= 50) {
                return Mono.error(ApiException.conflict("Không tạo được slug duy nhất cho tiêu đề này"));
            }
            return next(base, attempt + 1, exceptId);
        });
    }

    static String slugify(String title) {
        String slug = TextNormalizer.fold(title).replace(' ', '-');
        return slug.isEmpty() ? "tai-lieu" : slug;
    }

    private record Valid(String title, String content, List<String> tags, boolean active) {
    }
}
