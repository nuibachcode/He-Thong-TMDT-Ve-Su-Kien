package vn.edu.tmdt.catalog.web;

import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.catalog.common.ApiResponse;
import vn.edu.tmdt.catalog.domain.Venue;
import vn.edu.tmdt.catalog.service.CatalogService;
import vn.edu.tmdt.catalog.service.VenueService;

@RestController
@RequestMapping("/api/admin")
public class AdminCatalogController {

    private final CatalogService catalog;
    private final VenueService venues;

    public AdminCatalogController(CatalogService catalog, VenueService venues) {
        this.catalog = catalog;
        this.venues = venues;
    }

    @GetMapping("/pending")
    public ApiResponse<List<CatalogService.PendingView>> pending() {
        return ApiResponse.ok(catalog.pending());
    }

    @GetMapping("/content")
    public ApiResponse<List<CatalogService.AdminContent>> content(@RequestParam(required = false) String type,
                                                                  @RequestParam(required = false) String status,
                                                                  @RequestParam(required = false) String q) {
        return ApiResponse.ok(catalog.adminContent(type, status, q));
    }

    /** {@code note} is required for REJECTED and HIDDEN: it tells the organizer what to fix. */
    public record StatusRequest(String status, String note) {
    }

    @PatchMapping("/content/{type}/{id}/status")
    public ApiResponse<String> setStatus(@PathVariable String type, @PathVariable Long id,
                                         @RequestBody StatusRequest request) {
        return ApiResponse.ok("Đã cập nhật trạng thái",
                catalog.setContentStatus(type, id, request.status(), request.note()));
    }

    @GetMapping("/venues")
    public ApiResponse<List<Venue>> listVenues() {
        return ApiResponse.ok(venues.list());
    }

    @PostMapping("/venues")
    public ApiResponse<Venue> createVenue(@RequestBody VenueService.VenueInput input) {
        return ApiResponse.ok("Đã thêm địa điểm", venues.create(input));
    }

    @DeleteMapping("/venues/{id}")
    public ApiResponse<String> deleteVenue(@PathVariable Long id) {
        venues.delete(id);
        return ApiResponse.ok("Đã xoá địa điểm", "ok");
    }
}
