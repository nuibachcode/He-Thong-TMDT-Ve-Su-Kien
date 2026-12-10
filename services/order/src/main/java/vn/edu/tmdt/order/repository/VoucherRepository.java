package vn.edu.tmdt.order.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.edu.tmdt.order.domain.Voucher;

public interface VoucherRepository extends JpaRepository<Voucher, Long> {

    Optional<Voucher> findByCodeIgnoreCase(String code);

    @Modifying
    @Query("update Voucher v set v.usedCount = v.usedCount + 1 "
            + "where v.id = :id and (v.usageLimit is null or v.usedCount < v.usageLimit)")
    int consume(@Param("id") Long id);

    @Modifying
    @Query("update Voucher v set v.usedCount = v.usedCount - 1 where v.id = :id and v.usedCount > 0")
    void releaseUsage(@Param("id") Long id);
}
