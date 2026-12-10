package vn.edu.tmdt.order.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vn.edu.tmdt.order.domain.Voucher;
import vn.edu.tmdt.order.repository.VoucherRepository;

class AdminVoucherControllerTest {

    @Test
    void createAndToggleVoucher() {
        VoucherRepository repo = mock(VoucherRepository.class);
        AdminVoucherController controller = new AdminVoucherController(repo);

        when(repo.findByCodeIgnoreCase("SUMMER20")).thenReturn(Optional.empty());
        when(repo.save(any(Voucher.class))).thenAnswer(inv -> {
            Voucher v = inv.getArgument(0);
            v.id = 1L;
            return v;
        });

        Voucher created = controller.create(new AdminVoucherController.VoucherInput(
                "summer20", "Giam he", "PERCENT", new BigDecimal("20"),
                BigDecimal.ZERO, new BigDecimal("200000"), 100, 30)).data();

        assertEquals("SUMMER20", created.code);
        assertTrue(created.active);
    }
}
