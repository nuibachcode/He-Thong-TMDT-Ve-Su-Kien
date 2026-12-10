package vn.edu.tmdt.catalog.service;

import java.util.List;
import org.springframework.stereotype.Service;
import vn.edu.tmdt.catalog.common.AppException;
import vn.edu.tmdt.catalog.domain.Venue;
import vn.edu.tmdt.catalog.repository.VenueRepository;

@Service
public class VenueService {

    public record VenueInput(String name, String address, String city, Integer capacity) {
    }

    private final VenueRepository venues;
    private final SequenceService sequence;

    public VenueService(VenueRepository venues, SequenceService sequence) {
        this.venues = venues;
        this.sequence = sequence;
    }

    public List<Venue> list() {
        return venues.findAll();
    }

    public Venue create(VenueInput input) {
        if (input.name() == null || input.name().isBlank()) {
            throw AppException.badRequest("Tên địa điểm không được để trống");
        }
        Venue venue = new Venue();
        venue.id = sequence.next("venue");
        venue.name = input.name().trim();
        venue.address = input.address() == null ? "" : input.address().trim();
        venue.city = input.city() == null || input.city().isBlank() ? "TP. Hồ Chí Minh" : input.city().trim();
        venue.capacity = input.capacity();
        return venues.save(venue);
    }

    public void delete(Long id) {
        if (!venues.existsById(id)) {
            throw AppException.notFound("Không tìm thấy địa điểm");
        }
        venues.deleteById(id);
    }
}
