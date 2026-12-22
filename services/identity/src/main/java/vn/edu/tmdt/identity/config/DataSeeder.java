package vn.edu.tmdt.identity.config;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.edu.tmdt.identity.domain.OrganizerRequest;
import vn.edu.tmdt.identity.domain.OrganizerRequestRepository;
import vn.edu.tmdt.identity.domain.Role;
import vn.edu.tmdt.identity.domain.User;
import vn.edu.tmdt.identity.domain.UserRepository;

/**
 * Demo accounts. The insert order fixes the ids (1..18 on an empty database), and the catalog
 * seeder (resources/demo/catalog.json) refers to organizers and customers by these ids, so new
 * accounts go at the end of the list.
 */
@Configuration
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);
    private static final String CUSTOMER_PASSWORD = "User@12345";
    private static final String ORGANIZER_PASSWORD = "Org@12345";

    private record Account(String email, String fullName, String phone, String interests) {
    }

    // ids 7..17, buyers and reviewers in the demo history.
    private static final List<Account> CUSTOMERS = List.of(
            new Account("minhanh.nguyen@demo.vn", "Nguyễn Minh Anh", "0901234567", "music,theater"),
            new Account("quocbao.tran@demo.vn", "Trần Quốc Bảo", "0912345670", "sport,music"),
            new Account("thuha.le@demo.vn", "Lê Thu Hà", "0987654321", "workshop,tour"),
            new Account("duchuy.pham@demo.vn", "Phạm Đức Huy", "0934567890", "sport,tour"),
            new Account("gialinh.hoang@demo.vn", "Hoàng Gia Linh", "0978123456", "music,workshop"),
            new Account("thanhtam.vu@demo.vn", "Vũ Thanh Tâm", "0965432187", "theater,tour"),
            new Account("khanhvy.dang@demo.vn", "Đặng Khánh Vy", "0909876543", "music,tour"),
            new Account("hoangnam.bui@demo.vn", "Bùi Hoàng Nam", "0918765432", "sport"),
            new Account("ngocmai.do@demo.vn", "Đỗ Ngọc Mai", "0947654321", "workshop,music"),
            new Account("tuankiet.ngo@demo.vn", "Ngô Tuấn Kiệt", "0923456789", "sport,theater"),
            new Account("phuongthao.ly@demo.vn", "Lý Phương Thảo", "0932145678", "workshop"));

    @Bean
    public ApplicationRunner seedUsers(UserRepository users, OrganizerRequestRepository requests,
                                       PasswordEncoder encoder) {
        return args -> {
            if (users.count() > 0) {
                return;
            }
            Instant now = Instant.now();
            // 1..4: the accounts listed in the README.
            create(users, encoder, "admin@demo.vn", "Admin@123", "Quản trị viên", "0240000000", Role.ADMIN, 120);
            User organizer = create(users, encoder, "organizer@demo.vn", ORGANIZER_PASSWORD, "Nhà tổ chức Demo",
                    "0281234567", Role.ORGANIZER, 110);
            create(users, encoder, "customer@demo.vn", CUSTOMER_PASSWORD, "Khách Hàng Demo", "0987000111",
                    Role.CUSTOMER, 100);
            User partner = create(users, encoder, "doitac@demo.vn", "Partner@123", "Đối Tác Demo", "0912345678",
                    Role.CUSTOMER, 20);

            // 5..6: two more sellers, approved through the same application flow.
            User saigonLive = create(users, encoder, "saigonlive@demo.vn", ORGANIZER_PASSWORD,
                    "Saigon Live Entertainment", "0283456789", Role.ORGANIZER, 95);
            User vietXanh = create(users, encoder, "vietxanh@demo.vn", ORGANIZER_PASSWORD,
                    "Du lịch Việt Xanh", "0243999888", Role.ORGANIZER, 90);

            // 7..17: customers.
            int age = 85;
            User lastCustomer = null;
            for (Account account : CUSTOMERS) {
                lastCustomer = create(users, encoder, account.email(), CUSTOMER_PASSWORD, account.fullName(),
                        account.phone(), Role.CUSTOMER, age);
                lastCustomer.interests = account.interests();
                users.save(lastCustomer);
                age -= 6;
            }

            // 18: a locked account, so the admin's user list shows both states.
            User locked = create(users, encoder, "spam.account@demo.vn", CUSTOMER_PASSWORD, "Tài khoản vi phạm",
                    null, Role.CUSTOMER, 15);
            locked.enabled = false;
            users.save(locked);

            request(requests, organizer, "Nhà tổ chức Demo", "0281234567",
                    "Đơn vị tổ chức hòa nhạc, sân khấu và workshop tại Hà Nội và TP. Hồ Chí Minh.",
                    "APPROVED", null, now.minus(112, ChronoUnit.DAYS));
            request(requests, saigonLive, "Saigon Live Entertainment", "0283456789",
                    "Tổ chức liveshow, hài độc thoại và giải chạy tại TP. Hồ Chí Minh, Đà Nẵng.",
                    "APPROVED", null, now.minus(96, ChronoUnit.DAYS));
            request(requests, vietXanh, "Du lịch Việt Xanh", "0243999888",
                    "Lữ hành nội địa có giấy phép, chuyên tour miền Bắc, miền Trung và biển đảo.",
                    "APPROVED", null, now.minus(91, ChronoUnit.DAYS));
            request(requests, lastCustomer, "Hội chợ Đồ Cũ Xanh", "0932145678",
                    "Muốn bán vé hội chợ đồ cũ cuối tuần.",
                    "REJECTED", "Chưa có thông tin pháp lý (giấy phép kinh doanh hoặc hồ sơ tổ chức). "
                            + "Bạn bổ sung rồi gửi lại nhé.", now.minus(9, ChronoUnit.DAYS));
            // A customer whose application to sell is waiting, so the admin's review queue is not empty.
            request(requests, partner, "Công ty Sự kiện Ánh Sao", "0912345678",
                    "Tổ chức đêm nhạc acoustic và workshop cuối tuần tại Hà Nội, 3 năm kinh nghiệm.",
                    "PENDING", null, now.minus(1, ChronoUnit.DAYS));
            log.info("Da seed {} tai khoan demo va {} yeu cau nha to chuc", users.count(), requests.count());
        };
    }

    private User create(UserRepository users, PasswordEncoder encoder, String email, String password,
                        String fullName, String phone, Role role, int daysAgo) {
        User user = new User();
        user.email = email;
        user.password = encoder.encode(password);
        user.fullName = fullName;
        user.phone = phone;
        user.role = role;
        user.enabled = true;
        user.createdAt = Instant.now().minus(daysAgo, ChronoUnit.DAYS);
        return users.save(user);
    }

    private void request(OrganizerRequestRepository requests, User user, String organization, String phone,
                         String description, String status, String note, Instant createdAt) {
        OrganizerRequest request = new OrganizerRequest();
        request.userId = user.id;
        request.organizationName = organization;
        request.phone = phone;
        request.description = description;
        request.status = status;
        request.reviewNote = note;
        request.createdAt = createdAt;
        request.reviewedAt = "PENDING".equals(status) ? null : createdAt.plus(1, ChronoUnit.DAYS);
        requests.save(request);
    }
}
