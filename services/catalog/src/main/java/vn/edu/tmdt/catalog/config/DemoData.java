package vn.edu.tmdt.catalog.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;

/**
 * The demo data set in resources/demo/catalog.json: venues, events, tours, and who bought or
 * reviewed what. Days are relative to the day of seeding so the demo never looks out of date.
 */
record DemoData(Map<Long, Customer> customers, Map<String, VenueDef> venues, List<EventDef> events,
                List<TourDef> tours) {

    record Customer(String name, String email, String phone) {
    }

    record VenueDef(String name, String address, String city, int capacity) {
    }

    record TicketDef(String name, long price, int quota, int maxPerOrder) {
    }

    record ReviewDef(long userId, int rating, String comment) {
    }

    /** Who bought: confirmed buyers, plus cancelled and expired attempts for a realistic order list. */
    record Sales(List<Long> buyers, List<Long> cancelled, List<Long> expired, List<ReviewDef> reviews) {
    }

    record EventDef(String slug, String title, String category, long organizerId, String venue, int day,
                    String time, int minutes, String cover, String status, String reviewNote,
                    String description, List<TicketDef> tickets, Sales sales) {
    }

    record DepartureDef(int day, long price, int seats, Sales sales) {
    }

    record TourDef(String slug, String title, long organizerId, String destination, String departureCity,
                   int days, int nights, long price, String cover, String status, String description,
                   List<String> highlights, List<String> included, List<String> excluded,
                   List<DepartureDef> schedules) {
    }

    static DemoData load(ObjectMapper mapper) {
        try (InputStream in = new ClassPathResource("demo/catalog.json").getInputStream()) {
            return parse(mapper.readTree(in));
        } catch (IOException ex) {
            throw new UncheckedIOException("Khong doc duoc demo/catalog.json", ex);
        }
    }

    static DemoData parse(JsonNode root) {
        Map<Long, Customer> customers = new LinkedHashMap<>();
        root.path("customers").fields().forEachRemaining(entry -> customers.put(Long.valueOf(entry.getKey()),
                new Customer(entry.getValue().get(0).asText(), entry.getValue().get(1).asText(),
                        entry.getValue().get(2).asText())));

        Map<String, VenueDef> venues = new LinkedHashMap<>();
        root.path("venues").fields().forEachRemaining(entry -> venues.put(entry.getKey(),
                new VenueDef(entry.getValue().get(0).asText(), entry.getValue().get(1).asText(),
                        entry.getValue().get(2).asText(), entry.getValue().get(3).asInt())));

        List<EventDef> events = new ArrayList<>();
        for (JsonNode node : root.path("events")) {
            List<TicketDef> tickets = new ArrayList<>();
            for (JsonNode ticket : node.path("tickets")) {
                tickets.add(new TicketDef(ticket.get(0).asText(), ticket.get(1).asLong(), ticket.get(2).asInt(),
                        ticket.get(3).asInt()));
            }
            events.add(new EventDef(node.path("slug").asText(), node.path("title").asText(),
                    node.path("category").asText(), node.path("organizerId").asLong(), node.path("venue").asText(),
                    node.path("day").asInt(), node.path("time").asText("19:00"), node.path("minutes").asInt(120),
                    text(node, "cover"), node.path("status").asText("PUBLISHED"), text(node, "reviewNote"),
                    node.path("description").asText(), tickets, sales(node)));
        }

        List<TourDef> tours = new ArrayList<>();
        for (JsonNode node : root.path("tours")) {
            List<DepartureDef> schedules = new ArrayList<>();
            for (JsonNode schedule : node.path("schedules")) {
                schedules.add(new DepartureDef(schedule.path("day").asInt(), schedule.path("price").asLong(),
                        schedule.path("seats").asInt(), sales(schedule)));
            }
            tours.add(new TourDef(node.path("slug").asText(), node.path("title").asText(),
                    node.path("organizerId").asLong(), node.path("destination").asText(),
                    node.path("departureCity").asText(), node.path("days").asInt(), node.path("nights").asInt(),
                    node.path("price").asLong(), text(node, "cover"), node.path("status").asText("PUBLISHED"),
                    node.path("description").asText(),
                    strings(node, "highlights", List.of("Khám phá điểm nổi bật", "Ẩm thực địa phương",
                            "Hướng dẫn viên suốt tuyến")),
                    strings(node, "included", List.of("Khách sạn", "Ăn sáng", "Xe đưa đón", "Vé tham quan")),
                    strings(node, "excluded", List.of("Chi phí cá nhân", "Đồ uống ngoài chương trình")),
                    schedules));
        }
        return new DemoData(customers, venues, events, tours);
    }

    private static Sales sales(JsonNode node) {
        List<ReviewDef> reviews = new ArrayList<>();
        for (JsonNode review : node.path("reviews")) {
            reviews.add(new ReviewDef(review.get(0).asLong(), review.get(1).asInt(), review.get(2).asText()));
        }
        return new Sales(ids(node, "buyers"), ids(node, "cancelled"), ids(node, "expired"), reviews);
    }

    private static List<Long> ids(JsonNode node, String field) {
        List<Long> out = new ArrayList<>();
        node.path(field).forEach(value -> out.add(value.asLong()));
        return out;
    }

    private static List<String> strings(JsonNode node, String field, List<String> fallback) {
        if (!node.has(field)) {
            return fallback;
        }
        List<String> out = new ArrayList<>();
        node.path(field).forEach(value -> out.add(value.asText()));
        return out;
    }

    private static String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }
}
