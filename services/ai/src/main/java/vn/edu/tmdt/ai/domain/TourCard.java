package vn.edu.tmdt.ai.domain;

import java.util.ArrayList;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "tour_cards")
public class TourCard {

    @Id
    public Long id;
    public String title;
    public String slug;
    public String destination;
    public String departureCity;
    public int durationDays;
    public int durationNights;
    public long basePrice;
    public String coverImageUrl;
    public List<String> tags = new ArrayList<>();
    public int popularity;
    /** Schedule ids, used to match confirmed orders to this tour. */
    public List<Long> refIds = new ArrayList<>();
    /** Seats sold through confirmed orders, counted from order.confirmed messages. */
    public long bookings;
    /** ISO dates (yyyy-MM-dd), kept as text so MongoDB never shifts them across time zones. */
    public List<String> departureDates = new ArrayList<>();
}
