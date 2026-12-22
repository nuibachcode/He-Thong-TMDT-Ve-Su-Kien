package vn.edu.tmdt.identity.config;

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

@Configuration
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    @Bean
    public ApplicationRunner seedUsers(UserRepository users, OrganizerRequestRepository requests,
                                       PasswordEncoder encoder) {
        return args -> {
            if (users.count() > 0) {
                return;
            }
            create(users, encoder, "admin@demo.vn", "Admin@123", "Quản trị viên", Role.ADMIN);
            create(users, encoder, "organizer@demo.vn", "Org@12345", "Nhà tổ chức Demo", Role.ORGANIZER);
            create(users, encoder, "customer@demo.vn", "User@12345", "Khách Hàng Demo", Role.CUSTOMER);
            // A customer whose application to sell is waiting, so the admin's review queue is not empty.
            User partner = create(users, encoder, "doitac@demo.vn", "Partner@123", "Đối Tác Demo", Role.CUSTOMER);
            OrganizerRequest request = new OrganizerRequest();
            request.userId = partner.id;
            request.organizationName = "Công ty Sự kiện Ánh Sao";
            request.phone = "0912345678";
            request.description = "Tổ chức đêm nhạc acoustic và workshop cuối tuần tại Hà Nội, 3 năm kinh nghiệm.";
            requests.save(request);
            log.info("Da seed 4 tai khoan demo va 1 yeu cau nha to chuc cho duyet");
        };
    }

    private User create(UserRepository users, PasswordEncoder encoder, String email, String password,
                        String fullName, Role role) {
        User user = new User();
        user.email = email;
        user.password = encoder.encode(password);
        user.fullName = fullName;
        user.role = role;
        user.enabled = true;
        return users.save(user);
    }
}
