package vn.edu.tmdt.catalog.web;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.catalog.common.ApiResponse;
import vn.edu.tmdt.catalog.domain.Venue;
import vn.edu.tmdt.catalog.service.CatalogService;
import vn.edu.tmdt.catalog.service.VenueService;

@RestController
@RequestMapping("/api/public")
public class CatalogController {

    private final CatalogService catalog;
    private final VenueService venues;

    public CatalogController(CatalogService catalog, VenueService venues) {
        this.catalog = catalog;
        this.venues = venues;
    }

    @GetMapping("/events")
    public ApiResponse<List<CatalogService.EventCard>> events(@RequestParam(required = false) String q,
                                                              @RequestParam(required = false) String category) {
        return ApiResponse.ok(catalog.listEvents(q, category));
    }

    @GetMapping("/events/past")
    public ApiResponse<List<CatalogService.EventCard>> pastEvents(@RequestParam(defaultValue = "8") int limit) {
        return ApiResponse.ok(catalog.pastEvents(limit));
    }

    @GetMapping("/events/{slug}")
    public ApiResponse<CatalogService.EventDetail> event(@PathVariable String slug) {
        return ApiResponse.ok(catalog.eventDetail(slug));
    }

    @GetMapping("/tours")
    public ApiResponse<List<CatalogService.TourCard>> tours(@RequestParam(required = false) String q,
                                                           @RequestParam(required = false) String destination) {
        return ApiResponse.ok(catalog.listTours(q, destination));
    }

    @GetMapping("/tours/{slug}")
    public ApiResponse<CatalogService.TourDetail> tour(@PathVariable String slug) {
        return ApiResponse.ok(catalog.tourDetail(slug));
    }

    @GetMapping("/venues")
    public ApiResponse<List<Venue>> venues() {
        return ApiResponse.ok(venues.list());
    }
}
