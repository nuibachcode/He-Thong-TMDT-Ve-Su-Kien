package vn.edu.tmdt.ai.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.common.ApiException;
import vn.edu.tmdt.ai.domain.KnowledgeDocument;
import vn.edu.tmdt.ai.ingest.IngestService;
import vn.edu.tmdt.ai.repository.KnowledgeDocumentRepository;
import vn.edu.tmdt.ai.web.KnowledgeDocumentController.DocumentRequest;

class KnowledgeDocumentControllerTest {

    private final KnowledgeDocumentRepository documents = mock(KnowledgeDocumentRepository.class);
    private final IngestService ingest = mock(IngestService.class);
    private final KnowledgeDocumentController controller = new KnowledgeDocumentController(documents, ingest);

    private static KnowledgeDocument doc(Long id, String slug, String title) {
        return new KnowledgeDocument(id, slug, title, "Nội dung", List.of(), true, null, null);
    }

    private static DocumentRequest request(String title, String content) {
        return new DocumentRequest(title, content, List.of("a"), null);
    }

    private void assertStatus(Runnable action, HttpStatus status) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getStatus()).isEqualTo(status));
    }

    @Test
    void everyEndpointRejectsNonAdmin() {
        for (String role : new String[] {null, "USER", "ORGANIZER", "admin"}) {
            assertStatus(() -> controller.list(role).block(), HttpStatus.FORBIDDEN);
            assertStatus(() -> controller.create(request("T", "C"), role).block(), HttpStatus.FORBIDDEN);
            assertStatus(() -> controller.update(1L, request("T", "C"), role).block(), HttpStatus.FORBIDDEN);
            assertStatus(() -> controller.delete(1L, role).block(), HttpStatus.FORBIDDEN);
        }
        verifyNoInteractions(documents);
        verifyNoInteractions(ingest);
    }

    @Test
    void listReturnsAllDocumentsForAdmin() {
        when(documents.findAll()).thenReturn(Flux.just(doc(1L, "a", "A"), doc(2L, "b", "B")));

        assertThat(controller.list("ADMIN").block().data()).hasSize(2);
    }

    @Test
    void createRejectsInvalidInput() {
        assertStatus(() -> controller.create(request("  ", "C"), "ADMIN").block(), HttpStatus.BAD_REQUEST);
        assertStatus(() -> controller.create(request(null, "C"), "ADMIN").block(), HttpStatus.BAD_REQUEST);
        assertStatus(() -> controller.create(request("T", " "), "ADMIN").block(), HttpStatus.BAD_REQUEST);
        assertStatus(() -> controller.create(request("T".repeat(301), "C"), "ADMIN").block(),
                HttpStatus.BAD_REQUEST);
        assertStatus(() -> controller.create(request("T", "C".repeat(20001)), "ADMIN").block(),
                HttpStatus.BAD_REQUEST);
        assertStatus(() -> controller.create(new DocumentRequest("T", "C",
                List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"), true), "ADMIN").block(),
                HttpStatus.BAD_REQUEST);
        verify(documents, never()).insert(anyString(), anyString(), anyString(), any(), anyBoolean());
        verify(ingest, never()).requestReindex();
    }

    @Test
    void createGeneratesUniqueSlugAndRequestsReindex() {
        when(documents.slugExists("chinh-sach-hoan-ve", null)).thenReturn(Mono.just(true));
        when(documents.slugExists("chinh-sach-hoan-ve-2", null)).thenReturn(Mono.just(false));
        when(documents.insert(eq("chinh-sach-hoan-ve-2"), eq("Chính sách hoàn vé"), eq("Nội dung"),
                eq(List.of("a")), eq(true))).thenReturn(Mono.just(doc(5L, "chinh-sach-hoan-ve-2", "x")));

        var response = controller.create(request(" Chính sách hoàn vé ", "Nội dung"), "ADMIN").block();

        assertThat(response.success()).isTrue();
        assertThat(response.data().id()).isEqualTo(5L);
        verify(ingest).requestReindex();
    }

    @Test
    void updateKeepsSlugAndRequestsReindex() {
        when(documents.findById(3L)).thenReturn(Mono.just(doc(3L, "giu-slug", "Cũ")));
        when(documents.update(eq(3L), eq("giu-slug"), eq("Mới"), eq("Nội dung"), any(), eq(true)))
                .thenReturn(Mono.just(doc(3L, "giu-slug", "Mới")));

        assertThat(controller.update(3L, request("Mới", "Nội dung"), "ADMIN").block().data().title())
                .isEqualTo("Mới");
        verify(ingest).requestReindex();
    }

    @Test
    void updateMissingDocumentIsNotFound() {
        when(documents.findById(9L)).thenReturn(Mono.empty());

        assertStatus(() -> controller.update(9L, request("T", "C"), "ADMIN").block(), HttpStatus.NOT_FOUND);
        verify(ingest, never()).requestReindex();
    }

    @Test
    void deleteRequestsReindexOnlyWhenRowRemoved() {
        when(documents.delete(1L)).thenReturn(Mono.just(1L));
        when(documents.delete(2L)).thenReturn(Mono.just(0L));

        controller.delete(1L, "ADMIN").block();
        verify(ingest).requestReindex();

        assertStatus(() -> controller.delete(2L, "ADMIN").block(), HttpStatus.NOT_FOUND);
    }

    @Test
    void slugifyFoldsVietnameseAndFallsBack() {
        assertThat(KnowledgeDocumentController.slugify("Chính sách Đổi/Trả vé!")).isEqualTo("chinh-sach-doi-tra-ve");
        assertThat(KnowledgeDocumentController.slugify("???")).isEqualTo("tai-lieu");
    }
}
