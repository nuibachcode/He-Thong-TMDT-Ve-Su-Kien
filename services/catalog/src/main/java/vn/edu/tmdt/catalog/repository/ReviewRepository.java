package vn.edu.tmdt.catalog.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import vn.edu.tmdt.catalog.domain.Review;

public interface ReviewRepository extends MongoRepository<Review, Long> {

    List<Review> findByTargetTypeAndTargetIdOrderByCreatedAtDesc(String targetType, Long targetId);

    Optional<Review> findByTargetTypeAndTargetIdAndUserId(String targetType, Long targetId, Long userId);
}
