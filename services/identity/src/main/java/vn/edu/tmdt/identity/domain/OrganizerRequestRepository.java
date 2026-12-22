package vn.edu.tmdt.identity.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizerRequestRepository extends JpaRepository<OrganizerRequest, Long> {

    Optional<OrganizerRequest> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    boolean existsByUserIdAndStatus(Long userId, String status);

    List<OrganizerRequest> findAllByOrderByCreatedAtDesc();

    List<OrganizerRequest> findByStatusOrderByCreatedAtAsc(String status);

    long countByStatus(String status);
}
