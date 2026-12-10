package vn.edu.tmdt.catalog.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("reviews")
public class Review {

    @Id
    public Long id;
    public String targetType;
    public Long targetId;
    public Long userId;
    public String userName;
    public int rating;
    public String comment;
    public Instant createdAt;
}
