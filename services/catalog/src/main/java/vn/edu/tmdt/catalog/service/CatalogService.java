package vn.edu.tmdt.catalog.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import vn.edu.tmdt.catalog.common.AppException;
import vn.edu.tmdt.catalog.config.RabbitConfig;
import vn.edu.tmdt.catalog.domain.Event;
import vn.edu.tmdt.catalog.domain.ScheduleDef;
import vn.edu.tmdt.catalog.domain.TicketTypeDef;
import vn.edu.tmdt.catalog.domain.Tour;
import vn.edu.tmdt.catalog.domain.Review;
import vn.edu.tmdt.catalog.repository.EventRepository;
import vn.edu.tmdt.catalog.repository.ReviewRepository;
import vn.edu.tmdt.catalog.repository.TourRepository;

@Service
public class CatalogService {

    private static final Logger log = LoggerFactory.getLogger(CatalogService.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_TITLE_LENGTH = 200;
    private static final BigDecimal MAX_PRICE = BigDecimal.valueOf(9_999_999_999L);

    public record EventCard(Long id, String title, String slug, String category, String coverImageUrl,
                            Instant startAt, String venueName, String city, BigDecimal minPrice,
                            double averageRating, int reviewCount) {
    }

    public record TicketView(Long id, String name, BigDecimal price, int remaining, int maxPerOrder) {
    }

    public record EventDetail(Long id, String title, String slug, String category, String coverImageUrl,
                              Instant startAt, String venueName, String city, BigDecimal minPrice,
                              Instant endAt, String description, String address,
                              List<TicketView> tickets) {
    }

    public record TourCard(Long id, String title, String slug, String destination, String departureCity,
                           int durationDays, int durationNights, BigDecimal basePrice, String coverImageUrl,
                           double averageRating, int reviewCount) {
    }

    /** Average stars and number of reviews shown on cards. */
    public record Rating(double average, int count) {
        static final Rating NONE = new Rating(0, 0);
    }

    public record ScheduleView(Long id, LocalDate departureDate, LocalDate returnDate,
                               BigDecimal price, int remaining) {
    }

    public record TourDetail(Long id, String title, String slug, String destination, String departureCity,
                             int durationDays, int durationNights, BigDecimal basePrice, String coverImageUrl,
                             String description, List<String> highlights, List<String> included,
                             List<String> excluded, List<ScheduleView> schedules) {
    }

    public record OrgEvent(Long id, String title, String slug, String status, String category,
                           Instant startAt, int sold, int quota, String reviewNote) {
    }

    public record OrgTour(Long id, String title, String slug, String status, String destination,
                          int durationDays, BigDecimal basePrice, int sold, int quota, String reviewNote) {
    }

    public record OrgTicketType(Long id, String name, BigDecimal price, int quota, int maxPerOrder, int sold) {
    }

    /** Everything the organizer's edit form needs, in the order updates are applied. */
    public record OrgEventDetail(Long id, String title, String slug, String status, String reviewNote,
                                 String category, String description, String coverImageUrl, String venueName,
                                 String address, String city, Instant startAt, Instant endAt,
                                 List<OrgTicketType> tickets) {
    }

    public record OrgSchedule(Long id, LocalDate departureDate, LocalDate returnDate, BigDecimal price,
                              int seatsTotal, int sold) {
    }

    public record OrgTourDetail(Long id, String title, String slug, String status, String reviewNote,
                                String destination, String departureCity, int durationDays, int durationNights,
                                BigDecimal basePrice, String description, String coverImageUrl,
                                List<String> highlights, List<String> included, List<String> excluded,
                                List<OrgSchedule> schedules) {
    }

    /** One row of the admin's content list. */
    public record AdminContent(Long id, String type, String title, String slug, String status, String reviewNote,
                               Long organizerId, String place, Instant startsAt, Instant createdAt) {
    }

    public record PendingView(Long id, String title, String type, String status) {
    }

    public record CreatedTour(Long id, String title, String status) {
    }

    public record TicketInput(String name, BigDecimal price, Integer quota, Integer maxPerOrder) {
    }

    public record EventInput(String title, String category, String description, String startAt, String endAt,
                             String coverImageUrl, String venueName, String address, String city,
                             List<TicketInput> tickets) {
    }

    public record ScheduleInput(LocalDate departureDate, LocalDate returnDate, BigDecimal price,
                                Integer seatsTotal) {
    }

    public record TourInput(String title, String destination, String departureCity, Integer durationDays,
                            Integer durationNights, BigDecimal basePrice, String description,
                            String highlights, String included, String excluded, String coverImageUrl,
                            List<ScheduleInput> schedules) {
    }

    public record ItemMeta(String refType, Long refId, String name, BigDecimal price, Integer maxPerOrder,
                           Long organizerId, Long contentId, String contentTitle, String status,
                           Instant startsAt, String contentSlug) {
    }

    public record PublishedTicket(String name, BigDecimal price, Long id) {
    }

    public record PublishedEvent(Long id, String title, String slug, String category, String description,
                                 String venueName, String address, String city, Instant startAt, Instant endAt,
                                 BigDecimal minPrice, String coverImageUrl, List<PublishedTicket> tickets) {
    }

    public record PublishedSchedule(LocalDate departureDate, LocalDate returnDate, BigDecimal price, Long id) {
    }

    public record PublishedTour(Long id, String title, String slug, String destination, String departureCity,
                                int durationDays, int durationNights, BigDecimal basePrice,
                                String coverImageUrl, String description, List<String> highlights,
                                List<String> included, List<String> excluded,
                                List<PublishedSchedule> schedules) {
    }

    public record PublishedContent(List<PublishedEvent> events, List<PublishedTour> tours) {
    }

    private final EventRepository events;
    private final TourRepository tours;
    private final SequenceService sequence;
    private final InventoryClient inventory;
    private final RabbitTemplate rabbit;
    private final ReviewRepository reviews;

    @Autowired
    public CatalogService(EventRepository events, TourRepository tours, SequenceService sequence,
                          InventoryClient inventory, RabbitTemplate rabbit, ReviewRepository reviews) {
        this.events = events;
        this.tours = tours;
        this.sequence = sequence;
        this.inventory = inventory;
        this.rabbit = rabbit;
        this.reviews = reviews;
    }

    /** Without reviews (unit tests): cards show no rating. */
    CatalogService(EventRepository events, TourRepository tours, SequenceService sequence,
                   InventoryClient inventory, RabbitTemplate rabbit) {
        this(events, tours, sequence, inventory, rabbit, null);
    }

    // ---------- PUBLIC ----------

    public List<EventCard> listEvents(String q, String category) {
        String needle = q == null ? "" : q.trim().toLowerCase();
        String cat = category == null ? "" : category.trim().toLowerCase();
        Instant now = Instant.now();
        List<Event> rows = events.findByStatusOrderByStartAtAsc("PUBLISHED").stream()
                .filter(event -> onSale(event, now))
                .filter(event -> needle.isBlank() || event.title.toLowerCase().contains(needle))
                .filter(event -> cat.isBlank() || cat.equalsIgnoreCase(event.category))
                .toList();
        return eventCards(rows);
    }

    /** Events that already took place, newest first, so visitors can read what attendees said. */
    public List<EventCard> pastEvents(int limit) {
        Instant now = Instant.now();
        List<Event> rows = events.findByStatusOrderByStartAtAsc("PUBLISHED").stream()
                .filter(event -> !onSale(event, now))
                .sorted(Comparator.comparing((Event event) -> event.startAt).reversed())
                .limit(Math.max(1, Math.min(limit, 24)))
                .toList();
        return eventCards(rows);
    }

    public EventDetail eventDetail(String slug) {
        Event event = events.findBySlug(slug)
                .filter(value -> "PUBLISHED".equals(value.status))
                .orElseThrow(() -> AppException.notFound("Không tìm thấy sự kiện"));
        ensureEventStock(event);
        Map<Long, Integer> remaining = inventory.remaining("TICKET",
                event.ticketTypes.stream().map(t -> t.id).toList());
        List<TicketView> tickets = event.ticketTypes.stream()
                .map(ticket -> new TicketView(ticket.id, ticket.name, ticket.price,
                        remaining.getOrDefault(ticket.id, ticket.quota), ticket.maxPerOrder))
                .toList();
        return new EventDetail(event.id, event.title, event.slug, event.category, event.coverImageUrl,
                event.startAt, event.venueName, event.city, event.minPrice(), event.endAt,
                event.description, event.address, tickets);
    }

    public List<TourCard> listTours(String q, String destination) {
        String needle = q == null ? "" : q.trim().toLowerCase();
        String dest = destination == null ? "" : destination.trim().toLowerCase();
        Instant now = Instant.now();
        List<Tour> rows = tours.findByStatusOrderByCreatedAtDesc("PUBLISHED").stream()
                .filter(tour -> !upcomingSchedules(tour, now).isEmpty())
                .filter(tour -> needle.isBlank() || tour.title.toLowerCase().contains(needle)
                        || (tour.destination != null && tour.destination.toLowerCase().contains(needle)))
                .filter(tour -> dest.isBlank() || tour.destination.toLowerCase().contains(dest))
                .toList();
        Map<Long, Rating> ratings = ratings("TOUR", rows.stream().map(tour -> tour.id).toList());
        return rows.stream()
                .map(tour -> tourCard(tour, ratings.getOrDefault(tour.id, Rating.NONE)))
                .toList();
    }

    public TourDetail tourDetail(String slug) {
        Tour tour = tours.findBySlug(slug)
                .filter(value -> "PUBLISHED".equals(value.status))
                .orElseThrow(() -> AppException.notFound("Không tìm thấy tour"));
        ensureTourStock(tour);
        Map<Long, Integer> remaining = inventory.remaining("SCHEDULE",
                tour.schedules.stream().map(s -> s.id).toList());
        List<ScheduleView> schedules = upcomingSchedules(tour, Instant.now()).stream()
                .map(schedule -> new ScheduleView(schedule.id, schedule.departureDate, schedule.returnDate,
                        schedule.price, remaining.getOrDefault(schedule.id, schedule.seatsTotal)))
                .toList();
        return new TourDetail(tour.id, tour.title, tour.slug, tour.destination, tour.departureCity,
                tour.durationDays, tour.durationNights, tour.basePrice, tour.coverImageUrl,
                tour.description, tour.highlights, tour.included, tour.excluded, schedules);
    }

    // ---------- ORGANIZER ----------

    public List<OrgEvent> organizerEvents(Long organizerId) {
        return events.findByOrganizerIdOrderByStartAtDesc(organizerId).stream()
                .map(event -> {
                    ensureEventStock(event);
                    Map<Long, Integer> sold = inventory.sold("TICKET",
                            event.ticketTypes.stream().map(t -> t.id).toList());
                    int totalSold = event.ticketTypes.stream()
                            .mapToInt(t -> sold.getOrDefault(t.id, 0)).sum();
                    return new OrgEvent(event.id, event.title, event.slug, event.status, event.category,
                            event.startAt, totalSold, event.quota(), event.reviewNote);
                })
                .toList();
    }

    public OrgEventDetail organizerEvent(Long organizerId, Long id) {
        Event event = events.findById(id)
                .filter(found -> found.organizerId.equals(organizerId))
                .orElseThrow(() -> AppException.notFound("Không tìm thấy sự kiện"));
        Map<Long, Integer> sold = inventory.sold("TICKET", event.ticketTypes.stream().map(t -> t.id).toList());
        return new OrgEventDetail(event.id, event.title, event.slug, event.status, event.reviewNote, event.category,
                event.description, event.coverImageUrl, event.venueName, event.address, event.city, event.startAt,
                event.endAt, event.ticketTypes.stream()
                        .map(t -> new OrgTicketType(t.id, t.name, t.price, t.quota, t.maxPerOrder,
                                sold.getOrDefault(t.id, 0)))
                        .toList());
    }

    public OrgTourDetail organizerTour(Long organizerId, Long id) {
        Tour tour = tours.findById(id)
                .filter(found -> found.organizerId.equals(organizerId))
                .orElseThrow(() -> AppException.notFound("Không tìm thấy tour"));
        Map<Long, Integer> sold = inventory.sold("SCHEDULE", tour.schedules.stream().map(s -> s.id).toList());
        return new OrgTourDetail(tour.id, tour.title, tour.slug, tour.status, tour.reviewNote, tour.destination,
                tour.departureCity, tour.durationDays, tour.durationNights, tour.basePrice, tour.description,
                tour.coverImageUrl, tour.highlights, tour.included, tour.excluded, tour.schedules.stream()
                        .map(sc -> new OrgSchedule(sc.id, sc.departureDate, sc.returnDate, sc.price, sc.seatsTotal,
                                sold.getOrDefault(sc.id, 0)))
                        .toList());
    }

    public OrgEvent createEvent(Long organizerId, EventInput input) {
        String title = requireTitle(input.title());
        if (input.tickets() == null || input.tickets().isEmpty()) {
            throw AppException.badRequest("Phải có ít nhất một loại vé");
        }
        requireNoNullElements(input.tickets(), "Loại vé không được để trống");
        Event event = new Event();
        event.organizerId = organizerId;
        event.title = title;
        event.category = input.category() == null ? "other" : input.category();
        event.description = input.description();
        event.coverImageUrl = input.coverImageUrl();
        event.venueName = blank(input.venueName()) ? "TicketGo Venue" : input.venueName();
        event.address = blank(input.address()) ? "Đang cập nhật" : input.address();
        event.city = blank(input.city()) ? "TP. Hồ Chí Minh" : input.city();
        event.startAt = parseInstant(input.startAt(), 20, 0);
        event.endAt = input.endAt() == null || input.endAt().isBlank()
                ? event.startAt.plusSeconds(2 * 3600)
                : parseInstant(input.endAt(), 22, 0);
        validateEventDates(null, null, event.startAt, event.endAt);
        event.createdAt = Instant.now();
        event.status = "PENDING";
        event.ticketTypes.addAll(input.tickets().stream().map(CatalogService::newTicket).toList());
        event.id = sequence.next("event");
        event.slug = slugify(event.title) + "-" + event.id;
        event.ticketTypes.forEach(def -> def.id = sequence.next("ticket"));
        events.save(event);
        ensureEventStock(event);
        publishChanged("EVENT", event.id);
        return new OrgEvent(event.id, event.title, event.slug, event.status, event.category,
                event.startAt, 0, event.quota(), event.reviewNote);
    }

    public CreatedTour createTour(Long organizerId, TourInput input) {
        String title = requireTitle(input.title());
        if (input.schedules() != null) {
            requireNoNullElements(input.schedules(), "Lịch khởi hành không được để trống");
        }
        Tour tour = new Tour();
        tour.organizerId = organizerId;
        tour.title = title;
        tour.destination = input.destination() == null ? "" : input.destination();
        tour.departureCity = input.departureCity() == null ? "" : input.departureCity();
        tour.durationDays = input.durationDays() == null ? 2 : input.durationDays();
        tour.durationNights = input.durationNights() == null ? 1 : input.durationNights();
        tour.basePrice = input.basePrice() == null ? BigDecimal.ZERO : input.basePrice();
        validateDuration(tour.durationDays, tour.durationNights);
        requirePrice(tour.basePrice);
        tour.description = input.description();
        tour.coverImageUrl = input.coverImageUrl();
        tour.highlights = parseLines(input.highlights());
        tour.included = parseLines(input.included());
        tour.excluded = parseLines(input.excluded());
        tour.createdAt = Instant.now();
        tour.status = "PENDING";
        if (input.schedules() != null) {
            for (ScheduleInput schedule : input.schedules()) {
                tour.schedules.add(newSchedule(schedule, tour));
            }
        }
        tour.id = sequence.next("tour");
        tour.slug = slugify(tour.title) + "-" + tour.id;
        tour.schedules.forEach(def -> def.id = sequence.next("schedule"));
        tours.save(tour);
        ensureTourStock(tour);
        publishChanged("TOUR", tour.id);
        return new CreatedTour(tour.id, tour.title, tour.status);
    }

    public List<OrgTour> organizerTours(Long organizerId) {
        return tours.findByOrganizerIdOrderByCreatedAtDesc(organizerId).stream()
                .map(tour -> {
                    ensureTourStock(tour);
                    Map<Long, Integer> sold = inventory.sold("SCHEDULE",
                            tour.schedules.stream().map(s -> s.id).toList());
                    int totalSold = tour.schedules.stream()
                            .mapToInt(s -> sold.getOrDefault(s.id, 0)).sum();
                    return new OrgTour(tour.id, tour.title, tour.slug, tour.status, tour.destination,
                            tour.durationDays, tour.basePrice, totalSold, tour.quota(), tour.reviewNote);
                })
                .toList();
    }

    public OrgEvent updateEvent(Long organizerId, Long id, EventInput input) {
        Event event = events.findById(id)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy sự kiện"));
        if (!event.organizerId.equals(organizerId)) {
            throw AppException.forbidden("Bạn không có quyền sửa sự kiện này");
        }
        String title = input.title() == null ? null : requireTitle(input.title());
        if (input.tickets() != null) {
            requireNoNullElements(input.tickets(), "Loại vé không được để trống");
            requireQuotaCoversSold(event, input.tickets());
        }
        List<Object> reviewedBefore = reviewedValues(event);
        Instant startBefore = event.startAt;
        Instant endBefore = event.endAt;
        if (title != null) {
            event.title = title;
        }
        if (input.category() != null && !input.category().isBlank()) {
            event.category = input.category();
        }
        if (input.description() != null) {
            event.description = input.description();
        }
        if (input.coverImageUrl() != null) {
            event.coverImageUrl = input.coverImageUrl();
        }
        if (!blank(input.venueName())) {
            event.venueName = input.venueName();
        }
        if (!blank(input.address())) {
            event.address = input.address();
        }
        if (!blank(input.city())) {
            event.city = input.city();
        }
        if (!blank(input.startAt())) {
            event.startAt = parseInstant(input.startAt(), 20, 0);
        }
        if (!blank(input.endAt())) {
            event.endAt = parseInstant(input.endAt(), 22, 0);
        }
        validateEventDates(startBefore, endBefore, event.startAt, event.endAt);
        if (input.tickets() != null) {
            for (int i = 0; i < input.tickets().size(); i++) {
                TicketInput ticket = input.tickets().get(i);
                if (i < event.ticketTypes.size()) {
                    TicketTypeDef def = event.ticketTypes.get(i);
                    def.name = ticket.name() == null ? def.name : ticket.name();
                    if (ticket.price() != null) {
                        def.price = requirePrice(ticket.price());
                    }
                    if (ticket.quota() != null) {
                        def.quota = requirePositive(ticket.quota(), "Số lượng vé phải từ 1 trở lên");
                    }
                    if (ticket.maxPerOrder() != null) {
                        def.maxPerOrder = requirePositive(ticket.maxPerOrder(),
                                "Số vé tối đa mỗi đơn phải từ 1 trở lên");
                    }
                } else {
                    event.ticketTypes.add(newTicket(ticket));
                }
            }
        }
        if ("PUBLISHED".equals(event.status) && !reviewedBefore.equals(reviewedValues(event))) {
            event.status = "PENDING";
        } else if ("REJECTED".equals(event.status) || "HIDDEN".equals(event.status)) {
            // Saving a rejected or taken-down item is how the organizer resubmits it for review.
            event.status = "PENDING";
        }
        if ("PENDING".equals(event.status)) {
            event.reviewNote = null;
        }
        // Ids are allocated only after every check passed, so a rejected request writes nothing.
        event.ticketTypes.stream().filter(def -> def.id == null)
                .forEach(def -> def.id = sequence.next("ticket"));
        events.save(event);
        ensureEventStock(event);
        publishChanged("EVENT", event.id);
        Map<Long, Integer> sold = inventory.sold("TICKET",
                event.ticketTypes.stream().map(t -> t.id).toList());
        int totalSold = event.ticketTypes.stream().mapToInt(t -> sold.getOrDefault(t.id, 0)).sum();
        return new OrgEvent(event.id, event.title, event.slug, event.status, event.category,
                event.startAt, totalSold, event.quota(), event.reviewNote);
    }

    public String deleteEvent(Long organizerId, Long id) {
        Event event = events.findById(id)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy sự kiện"));
        if (!event.organizerId.equals(organizerId)) {
            throw AppException.forbidden("Bạn không có quyền xoá sự kiện này");
        }
        // Creates rows that were never synced, so a missing row below means inventory did not answer.
        ensureEventStock(event);
        Map<Long, Integer> sold = requireSold("TICKET", event.ticketTypes.stream().map(t -> t.id).toList());
        int totalSold = sold.values().stream().mapToInt(Integer::intValue).sum();
        if (totalSold > 0) {
            event.status = "CANCELLED";
            events.save(event);
            publishChanged("EVENT", event.id);
            return "CANCELLED";
        }
        events.deleteById(id);
        publishChanged("EVENT", id);
        return "DELETED";
    }

    public OrgTour updateTour(Long organizerId, Long id, TourInput input) {
        Tour tour = tours.findById(id)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy tour"));
        if (!tour.organizerId.equals(organizerId)) {
            throw AppException.forbidden("Bạn không có quyền sửa tour này");
        }
        String title = input.title() == null ? null : requireTitle(input.title());
        if (input.schedules() != null) {
            requireNoNullElements(input.schedules(), "Lịch khởi hành không được để trống");
            requireSeatsCoverSold(tour, input.schedules());
        }
        List<Object> reviewedBefore = reviewedValues(tour);
        int daysBefore = tour.durationDays;
        if (title != null) {
            tour.title = title;
        }
        if (input.destination() != null) {
            tour.destination = input.destination();
        }
        if (input.departureCity() != null) {
            tour.departureCity = input.departureCity();
        }
        if (input.durationDays() != null) {
            tour.durationDays = requirePositive(input.durationDays(), "Số ngày phải từ 1 trở lên");
        }
        if (input.durationNights() != null) {
            if (input.durationNights() < 0) {
                throw AppException.badRequest("Số đêm không được âm");
            }
            tour.durationNights = input.durationNights();
        }
        if (input.basePrice() != null) {
            tour.basePrice = requirePrice(input.basePrice());
        }
        if (input.description() != null) {
            tour.description = input.description();
        }
        if (input.coverImageUrl() != null) {
            tour.coverImageUrl = input.coverImageUrl();
        }
        if (input.highlights() != null) {
            tour.highlights = parseLines(input.highlights());
        }
        if (input.included() != null) {
            tour.included = parseLines(input.included());
        }
        if (input.excluded() != null) {
            tour.excluded = parseLines(input.excluded());
        }
        if (input.schedules() != null) {
            for (int i = 0; i < input.schedules().size(); i++) {
                ScheduleInput schedule = input.schedules().get(i);
                if (i < tour.schedules.size()) {
                    applySchedule(tour.schedules.get(i), schedule, tour.durationDays,
                            tour.durationDays != daysBefore);
                } else {
                    tour.schedules.add(newSchedule(schedule, tour));
                }
            }
        }
        if ("PUBLISHED".equals(tour.status) && !reviewedBefore.equals(reviewedValues(tour))) {
            tour.status = "PENDING";
        } else if ("REJECTED".equals(tour.status) || "HIDDEN".equals(tour.status)) {
            // Saving a rejected or taken-down item is how the organizer resubmits it for review.
            tour.status = "PENDING";
        }
        if ("PENDING".equals(tour.status)) {
            tour.reviewNote = null;
        }
        tour.schedules.stream().filter(def -> def.id == null)
                .forEach(def -> def.id = sequence.next("schedule"));
        tours.save(tour);
        ensureTourStock(tour);
        publishChanged("TOUR", tour.id);
        Map<Long, Integer> sold = inventory.sold("SCHEDULE",
                tour.schedules.stream().map(s -> s.id).toList());
        int totalSold = tour.schedules.stream().mapToInt(s -> sold.getOrDefault(s.id, 0)).sum();
        return new OrgTour(tour.id, tour.title, tour.slug, tour.status, tour.destination,
                tour.durationDays, tour.basePrice, totalSold, tour.quota(), tour.reviewNote);
    }

    public String deleteTour(Long organizerId, Long id) {
        Tour tour = tours.findById(id)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy tour"));
        if (!tour.organizerId.equals(organizerId)) {
            throw AppException.forbidden("Bạn không có quyền xoá tour này");
        }
        ensureTourStock(tour);
        Map<Long, Integer> sold = requireSold("SCHEDULE", tour.schedules.stream().map(s -> s.id).toList());
        int totalSold = sold.values().stream().mapToInt(Integer::intValue).sum();
        if (totalSold > 0) {
            tour.status = "CANCELLED";
            tours.save(tour);
            publishChanged("TOUR", tour.id);
            return "CANCELLED";
        }
        tours.deleteById(id);
        publishChanged("TOUR", id);
        return "DELETED";
    }

    // ---------- ADMIN ----------

    public List<PendingView> pending() {
        List<PendingView> result = new ArrayList<>();
        events.findByStatusOrderByStartAtAsc("PENDING")
                .forEach(event -> result.add(new PendingView(event.id, event.title, "EVENT", event.status)));
        tours.findByStatusOrderByCreatedAtDesc("PENDING")
                .forEach(tour -> result.add(new PendingView(tour.id, tour.title, "TOUR", tour.status)));
        return result;
    }

    /** Every event and tour on the platform, newest first, optionally narrowed down. */
    public List<AdminContent> adminContent(String type, String status, String query) {
        String wantedStatus = blank(status) ? null : status.trim().toUpperCase();
        String needle = blank(query) ? null : query.trim().toLowerCase();
        List<AdminContent> result = new ArrayList<>();
        if (blank(type) || "EVENT".equalsIgnoreCase(type)) {
            events.findAll().forEach(event -> result.add(new AdminContent(event.id, "EVENT", event.title, event.slug,
                    event.status, event.reviewNote, event.organizerId, event.city, event.startAt, event.createdAt)));
        }
        if (blank(type) || "TOUR".equalsIgnoreCase(type)) {
            tours.findAll().forEach(tour -> result.add(new AdminContent(tour.id, "TOUR", tour.title, tour.slug,
                    tour.status, tour.reviewNote, tour.organizerId, tour.destination,
                    tour.schedules.stream().map(schedule -> schedule.departureDate)
                            .filter(java.util.Objects::nonNull).min(LocalDate::compareTo)
                            .map(date -> date.atStartOfDay(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toInstant())
                            .orElse(null),
                    tour.createdAt)));
        }
        return result.stream()
                .filter(row -> wantedStatus == null || wantedStatus.equals(row.status()))
                .filter(row -> needle == null || (row.title() != null && row.title().toLowerCase().contains(needle))
                        || (needle != null && row.place() != null && row.place().toLowerCase().contains(needle)))
                .sorted(java.util.Comparator.comparing(AdminContent::createdAt,
                        java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                .toList();
    }

    /**
     * Admin decision on an event or tour. PUBLISHED puts it on sale; REJECTED (still under review)
     * and HIDDEN (taken down after publishing) need a reason the organizer can act on.
     */
    public String setContentStatus(String type, Long id, String status, String note) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!List.of("PUBLISHED", "REJECTED", "HIDDEN", "PENDING").contains(normalized)) {
            throw AppException.badRequest("Trạng thái không hợp lệ");
        }
        String reason = blank(note) ? null : note.trim();
        if (("REJECTED".equals(normalized) || "HIDDEN".equals(normalized)) && reason == null) {
            throw AppException.badRequest("Vui lòng ghi lý do để nhà tổ chức biết cần sửa gì");
        }
        if (reason != null && reason.length() > 500) {
            throw AppException.badRequest("Lý do tối đa 500 ký tự");
        }
        String storedNote = "PUBLISHED".equals(normalized) || "PENDING".equals(normalized) ? null : reason;
        if ("EVENT".equalsIgnoreCase(type)) {
            Event event = events.findById(id).orElseThrow(() -> AppException.notFound("Không tìm thấy sự kiện"));
            requireDecidable(event.status);
            event.status = normalized;
            event.reviewNote = storedNote;
            events.save(event);
            ensureEventStock(event);
        } else if ("TOUR".equalsIgnoreCase(type)) {
            Tour tour = tours.findById(id).orElseThrow(() -> AppException.notFound("Không tìm thấy tour"));
            requireDecidable(tour.status);
            tour.status = normalized;
            tour.reviewNote = storedNote;
            tours.save(tour);
            ensureTourStock(tour);
        } else {
            throw AppException.badRequest("Loại nội dung không hợp lệ");
        }
        publishChanged(type.toUpperCase(), id);
        return normalized;
    }

    private static void requireDecidable(String current) {
        if ("CANCELLED".equals(current)) {
            throw AppException.conflict("Nội dung đã bị nhà tổ chức huỷ, không thể đổi trạng thái");
        }
    }

    // ---------- INTERNAL ----------

    public List<ItemMeta> items(String refType, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<ItemMeta> result = new ArrayList<>();
        if ("TICKET".equalsIgnoreCase(refType)) {
            for (Event event : events.findAll()) {
                boolean matched = event.ticketTypes.stream().anyMatch(ticket -> ids.contains(ticket.id));
                if (matched) {
                    ensureEventStock(event);
                }
                for (TicketTypeDef ticket : event.ticketTypes) {
                    if (ids.contains(ticket.id)) {
                        result.add(new ItemMeta("TICKET", ticket.id, event.title + " - " + ticket.name,
                                ticket.price, ticket.maxPerOrder, event.organizerId, event.id, event.title,
                                event.status, event.startAt, event.slug));
                    }
                }
            }
        } else if ("SCHEDULE".equalsIgnoreCase(refType)) {
            for (Tour tour : tours.findAll()) {
                boolean matched = tour.schedules.stream().anyMatch(schedule -> ids.contains(schedule.id));
                if (matched) {
                    ensureTourStock(tour);
                }
                for (ScheduleDef schedule : tour.schedules) {
                    if (ids.contains(schedule.id)) {
                        result.add(new ItemMeta("SCHEDULE", schedule.id,
                                tour.title + " - " + schedule.departureDate, schedule.price, 10,
                                tour.organizerId, tour.id, tour.title, tour.status,
                                startOfDay(schedule.departureDate), tour.slug));
                    }
                }
            }
        }
        return result;
    }

    /** Full snapshot of what is on sale, used by the AI service to rebuild its index. */
    public PublishedContent publishedContent() {
        Instant now = Instant.now();
        List<PublishedEvent> publishedEvents = events.findByStatusOrderByStartAtAsc("PUBLISHED").stream()
                .filter(event -> onSale(event, now))
                .map(event -> new PublishedEvent(event.id, event.title, event.slug, event.category,
                        event.description, event.venueName, event.address, event.city, event.startAt,
                        event.endAt, event.minPrice(), event.coverImageUrl,
                        event.ticketTypes.stream()
                                .map(ticket -> new PublishedTicket(ticket.name, ticket.price, ticket.id))
                                .toList()))
                .toList();
        List<PublishedTour> publishedTours = tours.findByStatusOrderByCreatedAtDesc("PUBLISHED").stream()
                .filter(tour -> !upcomingSchedules(tour, now).isEmpty())
                .map(tour -> new PublishedTour(tour.id, tour.title, tour.slug, tour.destination,
                        tour.departureCity, tour.durationDays, tour.durationNights, tour.basePrice,
                        tour.coverImageUrl, tour.description, tour.highlights, tour.included, tour.excluded,
                        upcomingSchedules(tour, now).stream()
                                .map(schedule -> new PublishedSchedule(schedule.departureDate,
                                        schedule.returnDate, schedule.price, schedule.id))
                                .toList()))
                .toList();
        return new PublishedContent(publishedEvents, publishedTours);
    }

    public boolean ownedBy(String refType, Long refId, Long organizerId) {
        if ("TICKET".equalsIgnoreCase(refType)) {
            return events.findAll().stream().anyMatch(event -> event.organizerId.equals(organizerId)
                    && event.ticketTypes.stream().anyMatch(t -> t.id.equals(refId)));
        }
        if ("SCHEDULE".equalsIgnoreCase(refType)) {
            return tours.findAll().stream().anyMatch(tour -> tour.organizerId.equals(organizerId)
                    && tour.schedules.stream().anyMatch(s -> s.id.equals(refId)));
        }
        return false;
    }

    public long organizerPendingCount(Long organizerId) {
        return organizerPendingCounts(organizerId).values().stream().mapToLong(Long::longValue).sum();
    }

    public Map<String, Long> organizerPendingCounts(Long organizerId) {
        long pendingEvents = events.findByOrganizerIdOrderByStartAtDesc(organizerId).stream()
                .filter(event -> "PENDING".equals(event.status)).count();
        long pendingTours = tours.findByOrganizerIdOrderByCreatedAtDesc(organizerId).stream()
                .filter(tour -> "PENDING".equals(tour.status)).count();
        return Map.of("pendingEvents", pendingEvents, "pendingTours", pendingTours);
    }

    public Map<String, Long> counts() {
        return Map.of("events", events.count(), "tours", tours.count(),
                "pendingEvents", events.countByStatus("PENDING"),
                "pendingTours", tours.countByStatus("PENDING"));
    }

    // ---------- HELPERS ----------

    private void ensureEventStock(Event event) {
        inventory.ensure(event.ticketTypes.stream()
                .map(ticket -> new InventoryClient.StockDef("TICKET", ticket.id,
                        event.title + " - " + ticket.name, ticket.price, ticket.quota,
                        ticket.maxPerOrder, event.organizerId))
                .toList());
    }

    private void ensureTourStock(Tour tour) {
        inventory.ensure(tour.schedules.stream()
                .map(schedule -> new InventoryClient.StockDef("SCHEDULE", schedule.id,
                        tour.title + " - " + schedule.departureDate, schedule.price, schedule.seatsTotal,
                        10, tour.organizerId))
                .toList());
    }

    // Fields an admin has to approve again; category, cover image and highlights are not part of it.
    private static List<Object> reviewedValues(Event event) {
        return Arrays.asList(text(event.title), text(event.description), millis(event.startAt),
                millis(event.endAt), text(event.venueName), text(event.address), text(event.city),
                event.ticketTypes.stream()
                        .map(t -> Arrays.asList(text(t.name), amount(t.price), t.quota, t.maxPerOrder))
                        .toList());
    }

    private static List<Object> reviewedValues(Tour tour) {
        return Arrays.asList(text(tour.title), text(tour.description), text(tour.destination),
                text(tour.departureCity), tour.durationDays, tour.durationNights, amount(tour.basePrice),
                lines(tour.included), lines(tour.excluded),
                tour.schedules.stream()
                        .map(s -> Arrays.asList(s.departureDate, s.returnDate, amount(s.price), s.seatsTotal))
                        .toList());
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static List<String> lines(List<String> value) {
        return value == null ? List.of() : value;
    }

    // Equal amounts with different scales must compare as equal, like BigDecimal.compareTo.
    private static BigDecimal amount(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros();
    }

    // MongoDB keeps milliseconds only.
    private static Instant millis(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MILLIS);
    }

    private static String requireTitle(String value) {
        String title = value == null ? "" : value.trim();
        if (title.isEmpty() || title.length() > MAX_TITLE_LENGTH) {
            throw AppException.badRequest("Tiêu đề phải có từ 1 đến " + MAX_TITLE_LENGTH + " ký tự");
        }
        return title;
    }

    private static BigDecimal requirePrice(BigDecimal price) {
        if (price.signum() < 0 || price.compareTo(MAX_PRICE) > 0) {
            throw AppException.badRequest("Giá phải nằm trong khoảng từ 0 đến " + MAX_PRICE);
        }
        return price;
    }

    private static int requirePositive(int value, String message) {
        if (value < 1) {
            throw AppException.badRequest(message);
        }
        return value;
    }

    private static void requireNoNullElements(List<?> values, String message) {
        if (values.stream().anyMatch(Objects::isNull)) {
            throw AppException.badRequest(message);
        }
    }

    private static void validateDuration(int days, int nights) {
        requirePositive(days, "Số ngày phải từ 1 trở lên");
        if (nights < 0) {
            throw AppException.badRequest("Số đêm không được âm");
        }
    }

    // Unchanged dates are accepted as they are, so past content can still be edited.
    private static void validateEventDates(Instant startBefore, Instant endBefore,
                                           Instant startAt, Instant endAt) {
        boolean startChanged = !Objects.equals(millis(startBefore), millis(startAt));
        boolean endChanged = !Objects.equals(millis(endBefore), millis(endAt));
        Instant now = Instant.now();
        if (startChanged && !startAt.isAfter(now)) {
            throw AppException.badRequest("Thời gian bắt đầu phải ở tương lai");
        }
        if ((startChanged || endChanged) && endAt != null && startAt != null && !endAt.isAfter(startAt)) {
            throw AppException.badRequest("Thời gian kết thúc phải sau thời gian bắt đầu");
        }
        if (endChanged && !endAt.isAfter(now)) {
            throw AppException.badRequest("Thời gian kết thúc phải ở tương lai");
        }
    }

    private static TicketTypeDef newTicket(TicketInput input) {
        TicketTypeDef def = new TicketTypeDef();
        def.name = input.name() == null ? "Standard" : input.name();
        def.price = requirePrice(input.price() == null ? BigDecimal.ZERO : input.price());
        def.quota = requirePositive(input.quota() == null ? 0 : input.quota(),
                "Số lượng vé phải từ 1 trở lên");
        def.maxPerOrder = requirePositive(input.maxPerOrder() == null ? 4 : input.maxPerOrder(),
                "Số vé tối đa mỗi đơn phải từ 1 trở lên");
        return def;
    }

    private static ScheduleDef newSchedule(ScheduleInput input, Tour tour) {
        ScheduleDef def = new ScheduleDef();
        def.price = tour.basePrice;
        if (input.seatsTotal() == null) {
            throw AppException.badRequest("Số chỗ phải từ 1 trở lên");
        }
        applySchedule(def, input, tour.durationDays, false);
        return def;
    }

    private static void applySchedule(ScheduleDef def, ScheduleInput input, int durationDays,
                                      boolean durationChanged) {
        LocalDate departure = input.departureDate() == null ? def.departureDate : input.departureDate();
        if (departure == null) {
            throw AppException.badRequest("Thiếu ngày khởi hành");
        }
        boolean departureChanged = !departure.equals(def.departureDate);
        LocalDate returning = input.returnDate();
        if (returning == null) {
            returning = departureChanged || durationChanged || def.returnDate == null
                    ? departure.plusDays(Math.max(1, durationDays - 1))
                    : def.returnDate;
        }
        boolean returnChanged = !returning.equals(def.returnDate);
        LocalDate today = LocalDate.now(ZONE);
        if (departureChanged && !departure.isAfter(today)) {
            throw AppException.badRequest("Ngày khởi hành phải ở tương lai");
        }
        if ((departureChanged || returnChanged) && returning.isBefore(departure)) {
            throw AppException.badRequest("Ngày về không được trước ngày khởi hành");
        }
        if (returnChanged && !returning.isAfter(today)) {
            throw AppException.badRequest("Ngày về phải ở tương lai");
        }
        def.departureDate = departure;
        def.returnDate = returning;
        if (input.price() != null) {
            def.price = requirePrice(input.price());
        }
        if (input.seatsTotal() != null) {
            def.seatsTotal = requirePositive(input.seatsTotal(), "Số chỗ phải từ 1 trở lên");
        }
    }

    private void requireQuotaCoversSold(Event event, List<TicketInput> inputs) {
        Map<Long, Integer> reduced = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(inputs.size(), event.ticketTypes.size()); i++) {
            TicketTypeDef def = event.ticketTypes.get(i);
            Integer quota = inputs.get(i).quota();
            if (quota != null && quota >= 1 && quota < def.quota) {
                reduced.put(def.id, quota);
            }
        }
        if (!reduced.isEmpty()) {
            ensureEventStock(event);
            requireNotBelowSold("TICKET", reduced);
        }
    }

    private void requireSeatsCoverSold(Tour tour, List<ScheduleInput> inputs) {
        Map<Long, Integer> reduced = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(inputs.size(), tour.schedules.size()); i++) {
            ScheduleDef def = tour.schedules.get(i);
            Integer seats = inputs.get(i).seatsTotal();
            if (seats != null && seats >= 1 && seats < def.seatsTotal) {
                reduced.put(def.id, seats);
            }
        }
        if (!reduced.isEmpty()) {
            ensureTourStock(tour);
            requireNotBelowSold("SCHEDULE", reduced);
        }
    }

    private void requireNotBelowSold(String refType, Map<Long, Integer> totals) {
        Map<Long, Integer> sold = requireSold(refType, List.copyOf(totals.keySet()));
        totals.forEach((id, total) -> {
            if (total < sold.get(id)) {
                throw AppException.badRequest("Số lượng không được thấp hơn số đã bán (" + sold.get(id) + ")");
            }
        });
    }

    // A missing row means inventory did not answer: refuse rather than assume nothing was sold.
    private Map<Long, Integer> requireSold(String refType, List<Long> ids) {
        Map<Long, Integer> sold = inventory.sold(refType, ids);
        if (!sold.keySet().containsAll(ids)) {
            throw AppException.conflict("Chưa kiểm tra được số vé đã bán, vui lòng thử lại");
        }
        return sold;
    }

    private List<EventCard> eventCards(List<Event> rows) {
        Map<Long, Rating> ratings = ratings("EVENT", rows.stream().map(event -> event.id).toList());
        return rows.stream().map(event -> {
            Rating rating = ratings.getOrDefault(event.id, Rating.NONE);
            return new EventCard(event.id, event.title, event.slug, event.category, event.coverImageUrl,
                    event.startAt, event.venueName, event.city, event.minPrice(), rating.average(), rating.count());
        }).toList();
    }

    private TourCard tourCard(Tour tour, Rating rating) {
        return new TourCard(tour.id, tour.title, tour.slug, tour.destination, tour.departureCity,
                tour.durationDays, tour.durationNights, tour.basePrice, tour.coverImageUrl,
                rating.average(), rating.count());
    }

    /** One query for all cards on the page instead of one per card. */
    private Map<Long, Rating> ratings(String targetType, List<Long> ids) {
        if (reviews == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Integer>> stars = new LinkedHashMap<>();
        for (Review review : reviews.findByTargetTypeAndTargetIdIn(targetType, ids)) {
            stars.computeIfAbsent(review.targetId, key -> new ArrayList<>()).add(review.rating);
        }
        Map<Long, Rating> out = new LinkedHashMap<>();
        stars.forEach((id, values) -> out.put(id, new Rating(
                Math.round(values.stream().mapToInt(Integer::intValue).average().orElse(0) * 10.0) / 10.0,
                values.size())));
        return out;
    }

    private void publishChanged(String type, Long id) {
        try {
            rabbit.convertAndSend(RabbitConfig.EXCHANGE, "catalog.content.changed",
                    type + ":" + id);
        } catch (RuntimeException ex) {
            log.warn("Khong gui duoc su kien catalog: {}", ex.getMessage());
        }
    }

    /** An event is on sale until it starts, the same rule booking applies. */
    static boolean onSale(Event event, Instant now) {
        return event.startAt == null || now.isBefore(event.startAt);
    }

    /** Departures that can still be booked: a schedule closes at 00:00 (Vietnam) of its departure day. */
    static List<ScheduleDef> upcomingSchedules(Tour tour, Instant now) {
        return tour.schedules.stream()
                .filter(schedule -> schedule.departureDate != null
                        && now.isBefore(startOfDay(schedule.departureDate)))
                .toList();
    }

    private static Instant startOfDay(LocalDate date) {
        return date == null ? null : date.atStartOfDay(ZONE).toInstant();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static List<String> parseLines(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split("[\\n,;]+"))
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .toList();
    }

    private static Instant parseInstant(String value, int hour, int minute) {
        if (value == null || value.isBlank()) {
            return LocalDate.now().plusDays(30).atTime(hour, minute).atZone(ZONE).toInstant();
        }
        try {
            return Instant.parse(value);
        } catch (Exception ignored) {
            // fall through
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (Exception ignored) {
            // fall through
        }
        try {
            return LocalDateTime.parse(value).atZone(ZONE).toInstant();
        } catch (Exception ex) {
            throw AppException.badRequest("Thời gian không hợp lệ: " + value);
        }
    }

    public static String slugify(String value) {
        return java.text.Normalizer.normalize(value == null ? "" : value.trim(),
                        java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase()
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
    }
}
