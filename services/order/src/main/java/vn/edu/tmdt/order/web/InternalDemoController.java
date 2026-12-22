package vn.edu.tmdt.order.web;

import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.order.service.DemoHistoryService;

/** Called once by the catalog seeder on a fresh install; not routed by the gateway. */
@RestController
@RequestMapping("/internal/demo")
public class InternalDemoController {

    private final DemoHistoryService history;

    public InternalDemoController(DemoHistoryService history) {
        this.history = history;
    }

    @PostMapping("/bookings")
    public DemoHistoryService.Result load(@RequestBody List<DemoHistoryService.DemoBooking> rows) {
        return history.load(rows);
    }
}
