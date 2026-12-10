package vn.edu.tmdt.order.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.order.common.ApiResponse;
import vn.edu.tmdt.order.common.AppException;
import vn.edu.tmdt.order.domain.Voucher;
import vn.edu.tmdt.order.repository.VoucherRepository;

@RestController
@RequestMapping("/api/admin/vouchers")
public class AdminVoucherController {

    public record VoucherInput(String code, String name, String discountType, BigDecimal discountValue,
                               BigDecimal minOrderAmount, BigDecimal maxDiscountAmount,
                               Integer usageLimit, Integer validDays) {
    }

    private final VoucherRepository vouchers;

    public AdminVoucherController(VoucherRepository vouchers) {
        this.vouchers = vouchers;
    }

    @GetMapping
    public ApiResponse<List<Voucher>> list() {
        return ApiResponse.ok(vouchers.findAll());
    }

    @PostMapping
    public ApiResponse<Voucher> create(@RequestBody VoucherInput input) {
        if (input.code() == null || input.code().isBlank()) {
            throw AppException.badRequest("Ma voucher khong duoc de trong");
        }
        String code = input.code().trim().toUpperCase();
        if (vouchers.findByCodeIgnoreCase(code).isPresent()) {
            throw AppException.conflict("Ma voucher da ton tai");
        }
        String type = input.discountType() == null ? "PERCENT" : input.discountType().trim().toUpperCase();
        if (!"PERCENT".equals(type) && !"FIXED".equals(type)) {
            throw AppException.badRequest("Loai giam gia chi nhan PERCENT hoac FIXED");
        }
        if (input.discountValue() == null || input.discountValue().compareTo(BigDecimal.ZERO) <= 0) {
            throw AppException.badRequest("Gia tri giam phai lon hon 0");
        }
        Voucher v = new Voucher();
        v.code = code;
        v.name = input.name() == null || input.name().isBlank() ? "Uu dai " + code : input.name().trim();
        v.discountType = type;
        v.discountValue = input.discountValue();
        v.minOrderAmount = input.minOrderAmount() == null ? BigDecimal.ZERO : input.minOrderAmount();
        v.maxDiscountAmount = input.maxDiscountAmount();
        v.usageLimit = input.usageLimit();
        v.validFrom = Instant.now().minus(1, ChronoUnit.HOURS);
        int days = input.validDays() == null || input.validDays() <= 0 ? 30 : input.validDays();
        v.validTo = Instant.now().plus(days, ChronoUnit.DAYS);
        v.active = true;
        return ApiResponse.ok("Da tao voucher", vouchers.save(v));
    }

    @PatchMapping("/{id}/toggle")
    public ApiResponse<Voucher> toggle(@PathVariable Long id) {
        Voucher v = vouchers.findById(id)
                .orElseThrow(() -> AppException.notFound("Khong tim thay voucher"));
        v.active = !v.active;
        return ApiResponse.ok("Da cap nhat trang thai voucher", vouchers.save(v));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<String> delete(@PathVariable Long id) {
        if (!vouchers.existsById(id)) {
            throw AppException.notFound("Khong tim thay voucher");
        }
        vouchers.deleteById(id);
        return ApiResponse.ok("Da xoa voucher", "ok");
    }
}
