package vn.edu.tmdt.catalog.web;

import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.catalog.common.ApiResponse;
import vn.edu.tmdt.catalog.service.CatalogService;

@RestController
@RequestMapping("/api/organizer")
public class OrganizerCatalogController {

    private final CatalogService catalog;

    public OrganizerCatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/events")
    public ApiResponse<List<CatalogService.OrgEvent>> events(
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ApiResponse.ok(catalog.organizerEvents(userId));
    }

    @GetMapping("/events/{id}")
    public ApiResponse<CatalogService.OrgEventDetail> event(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable Long id) {
        return ApiResponse.ok(catalog.organizerEvent(userId, id));
    }

    @PostMapping("/events")
    public ApiResponse<CatalogService.OrgEvent> createEvent(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @RequestBody CatalogService.EventInput input) {
        return ApiResponse.ok("Đã gửi duyệt sự kiện", catalog.createEvent(userId, input));
    }

    @PutMapping("/events/{id}")
    public ApiResponse<CatalogService.OrgEvent> updateEvent(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable Long id,
            @RequestBody CatalogService.EventInput input) {
        return ApiResponse.ok("Đã cập nhật sự kiện", catalog.updateEvent(userId, id, input));
    }

    @DeleteMapping("/events/{id}")
    public ApiResponse<String> deleteEvent(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable Long id) {
        return ApiResponse.ok("Đã xử lý sự kiện", catalog.deleteEvent(userId, id));
    }

    @GetMapping("/tours")
    public ApiResponse<List<CatalogService.OrgTour>> tours(
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ApiResponse.ok(catalog.organizerTours(userId));
    }

    @GetMapping("/tours/{id}")
    public ApiResponse<CatalogService.OrgTourDetail> tour(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable Long id) {
        return ApiResponse.ok(catalog.organizerTour(userId, id));
    }

    @PostMapping("/tours")
    public ApiResponse<CatalogService.CreatedTour> createTour(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @RequestBody CatalogService.TourInput input) {
        return ApiResponse.ok("Đã gửi duyệt tour", catalog.createTour(userId, input));
    }

    @PutMapping("/tours/{id}")
    public ApiResponse<CatalogService.OrgTour> updateTour(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable Long id,
            @RequestBody CatalogService.TourInput input) {
        return ApiResponse.ok("Đã cập nhật tour", catalog.updateTour(userId, id, input));
    }

    @DeleteMapping("/tours/{id}")
    public ApiResponse<String> deleteTour(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable Long id) {
        return ApiResponse.ok("Đã xử lý tour", catalog.deleteTour(userId, id));
    }
}
