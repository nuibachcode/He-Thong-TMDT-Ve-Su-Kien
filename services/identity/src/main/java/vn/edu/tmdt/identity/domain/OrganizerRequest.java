package vn.edu.tmdt.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A customer's application to sell on TicketGo; an admin approves or rejects it. */
@Entity
@Table(name = "organizer_requests")
public class OrganizerRequest {

    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long userId;

    @Column(nullable = false, length = 160)
    public String organizationName;

    @Column(nullable = false, length = 20)
    public String phone;

    @Column(length = 1000)
    public String description;

    @Column(nullable = false, length = 16)
    public String status = Status.PENDING.name();

    /** Why it was rejected, shown to the applicant. */
    @Column(length = 500)
    public String reviewNote;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public Instant reviewedAt;
}
