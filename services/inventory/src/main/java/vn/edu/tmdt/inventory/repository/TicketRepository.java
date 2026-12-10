package vn.edu.tmdt.inventory.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import vn.edu.tmdt.inventory.domain.Ticket;

public interface TicketRepository extends JpaRepository<Ticket, Long> {

    List<Ticket> findByBookingCodeOrderByIdAsc(String bookingCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findByIdAndBookingCode(Long id, String bookingCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Ticket> findLockedByBookingCodeOrderByIdAsc(String bookingCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findByBookingCodeAndQrPayloadStartingWith(String bookingCode, String qrPayloadPrefix);

    void deleteByBookingCode(String bookingCode);
}
