package vn.edu.tmdt.order.repository;

import java.math.BigDecimal;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import vn.edu.tmdt.order.domain.Booking;
import vn.edu.tmdt.order.domain.BookingStatus;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    Optional<Booking> findByCode(String code);

    Optional<Booking> findByCodeAndUserId(String code, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Booking> findLockedByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Booking> findLockedByCodeAndUserId(String code, Long userId);

    List<Booking> findByUserIdOrderByCreatedAtDesc(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Booking> findByStatusAndExpiresAtLessThanEqualOrderById(BookingStatus status, Instant now);

    List<Booking> findByStatus(BookingStatus status);

    /** Bookings containing at least one line sold by this organizer. */
    List<Booking> findDistinctByItemsOrganizerIdOrderByCreatedAtDesc(Long organizerId);

    List<Booking> findTop300ByOrderByCreatedAtDesc();

    boolean existsByUserIdAndBookingTypeAndStatusAndItemsRefIdIn(Long userId, String bookingType,
                                                                 BookingStatus status, Collection<Long> refIds);

    long countByStatus(BookingStatus status);

    @Query("select coalesce(sum(b.price.totalAmount), 0) from Booking b where b.status = :status")
    BigDecimal sumTotalByStatus(BookingStatus status);
}
