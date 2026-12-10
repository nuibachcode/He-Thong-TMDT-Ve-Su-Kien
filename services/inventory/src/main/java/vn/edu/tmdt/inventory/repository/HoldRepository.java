package vn.edu.tmdt.inventory.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import vn.edu.tmdt.inventory.domain.Hold;

public interface HoldRepository extends JpaRepository<Hold, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Hold> findByBookingCodeOrderByIdAsc(String bookingCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Hold> findByStatusAndExpiresAtLessThanEqualOrderById(String status, Instant now);
}
