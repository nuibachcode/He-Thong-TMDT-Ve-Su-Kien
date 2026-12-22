package vn.edu.tmdt.order.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.tmdt.order.client.CatalogClient;
import vn.edu.tmdt.order.client.IdentityClient;
import vn.edu.tmdt.order.client.InventoryClient;
import vn.edu.tmdt.order.common.AppException;
import vn.edu.tmdt.order.config.RabbitConfig;
import vn.edu.tmdt.order.domain.Booking;
import vn.edu.tmdt.order.domain.BookingItem;
import vn.edu.tmdt.order.domain.BookingPrice;
import vn.edu.tmdt.order.domain.BookingStatus;
import vn.edu.tmdt.order.domain.Voucher;
import vn.edu.tmdt.order.repository.BookingRepository;
import vn.edu.tmdt.order.repository.VoucherRepository;

@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final int HOLD_MINUTES = 10;
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Random RANDOM = new Random();
    private static final ObjectMapper JSON = new ObjectMapper();
    // Largest value the numeric(12,2) money columns can hold.
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

    public record ItemInput(Long refId, Integer quantity) {
    }

    public record ItemView(Long id, String itemName, Integer quantity, BigDecimal unitPrice, BigDecimal amount) {
    }

    /**
     * contentSlug and startsAt let "Vé của tôi" link a booking back to its event/tour page and
     * offer "Viết đánh giá" once it has taken place. Null when the catalog cannot be reached.
     */
    public record Summary(String code, String bookingType, String status, BigDecimal totalAmount,
                          Instant createdAt, Instant expiresAt, int itemCount, String itemsSummary,
                          String contentSlug, Instant startsAt) {
    }

    public record Detail(String code, String bookingType, String status, BigDecimal subtotal,
                         BigDecimal discountAmount, BigDecimal totalAmount, String contactName,
                         String contactEmail, String contactPhone, String note, Instant createdAt,
                         Instant confirmedAt, Instant expiresAt, List<ItemView> items) {
    }

    /**
     * A booking as its organizer sees it: only their own lines, their share of the money, and the
     * buyer's contact details so they can reach attendees. Never the buyer's account id.
     */
    public record OrgBooking(String code, String bookingType, String status, String contactName,
                             String contactEmail, String contactPhone, BigDecimal totalAmount,
                             int quantity, Instant createdAt, Instant confirmedAt, String itemSummary) {
    }

    public record OrgTicket(Long ticketId, String itemName, int quantity, Instant checkedInAt) {
    }

    public record OrgBookingDetail(OrgBooking booking, String note, List<ItemView> items, List<OrgTicket> tickets) {
    }

    /** A booking as the platform admin sees it, for support and reconciliation. */
    public record AdminBooking(String code, Long userId, String bookingType, String status, String contactName,
                               String contactEmail, String contactPhone, BigDecimal subtotal,
                               BigDecimal discountAmount, BigDecimal totalAmount, Instant createdAt,
                               Instant confirmedAt, String itemsSummary) {
    }

    public record AdminBookingDetail(AdminBooking booking, String note, List<ItemView> items,
                                     List<OrgTicket> tickets) {
    }

    public record OrgStats(BigDecimal revenue, long orders, long ticketsSold, double fillRate,
                           long pendingEvents, long pendingTours) {
    }

    public record AdminStats(long users, long events, long tours, long bookings, BigDecimal revenue) {
    }

    public record InternalBooking(String code, Long userId, String status, BigDecimal totalAmount,
                                  Instant expiresAt, Instant confirmedAt) {
    }

    private final BookingRepository bookings;
    private final VoucherRepository vouchers;
    private final InventoryClient inventory;
    private final CatalogClient catalog;
    private final IdentityClient identity;
    private final RabbitTemplate rabbit;
    private final NotificationService notifications;

    public BookingService(BookingRepository bookings, VoucherRepository vouchers,
                          InventoryClient inventory, CatalogClient catalog, IdentityClient identity,
                          RabbitTemplate rabbit, NotificationService notifications) {
        this.bookings = bookings;
        this.vouchers = vouchers;
        this.inventory = inventory;
        this.catalog = catalog;
        this.identity = identity;
        this.rabbit = rabbit;
        this.notifications = notifications;
    }

    @Transactional
    public Summary create(Long userId, String email, String bookingType, List<ItemInput> input,
                          String voucherCode, String contactName, String contactEmail, String contactPhone,
                          String note) {
        if (userId == null) {
            throw AppException.unauthorized("Bạn cần đăng nhập");
        }
        if (input == null || input.isEmpty()) {
            throw AppException.badRequest("Đơn hàng phải có ít nhất 1 vé");
        }
        if (!"EVENT".equals(bookingType) && !"TOUR".equals(bookingType)) {
            throw AppException.badRequest("Loại đơn không hợp lệ");
        }
        String refType = "EVENT".equals(bookingType) ? "TICKET" : "SCHEDULE";
        List<InventoryClient.HoldItem> holdItems = holdItems(refType, input);
        List<Long> refIds = holdItems.stream().map(InventoryClient.HoldItem::refId).toList();
        List<CatalogClient.ItemMeta> metas = catalog.items(refType, refIds);
        if (metas.size() < refIds.size()
                || metas.stream().anyMatch(meta -> !"PUBLISHED".equals(meta.status()))) {
            throw AppException.conflict("Sự kiện/tour chưa mở bán hoặc không tồn tại");
        }
        Instant requestedAt = Instant.now();
        if (metas.stream().anyMatch(meta -> hasStarted(meta, requestedAt))) {
            throw AppException.conflict("Sự kiện/lịch khởi hành đã diễn ra, không thể đặt");
        }
        String code = generateCode();
        Instant now = Instant.now();
        Instant expiresAt = now.plus(HOLD_MINUTES, ChronoUnit.MINUTES);
        InventoryClient.HoldResult held = inventory.hold(code, expiresAt, holdItems);
        try {
            // No line amount or discount can exceed the subtotal, so checking it covers every money column.
            if (held.total().compareTo(MAX_AMOUNT) > 0) {
                throw AppException.badRequest("Tổng tiền đơn hàng vượt quá giới hạn cho phép");
            }
            Voucher voucher = resolveVoucher(voucherCode);
            BigDecimal discount = discountOf(voucher, held.total(), Instant.now());
            List<Booking.Item> items = held.items().stream()
                    .map(line -> new Booking.Item(line.refId(), line.itemName(), line.quantity(), line.unitPrice(),
                            line.organizerId()))
                    .toList();
            Booking booking = new Booking(code, userId, bookingType, items, discount,
                    voucher == null ? null : voucher.id,
                    contactName == null || contactName.isBlank() ? email : contactName,
                    contactEmail == null || contactEmail.isBlank() ? email : contactEmail,
                    contactPhone, note, now, expiresAt);
            bookings.saveAndFlush(booking);
            publish("order.created", code);
            return summary(booking);
        } catch (RuntimeException ex) {
            try {
                inventory.release(code);
            } catch (RuntimeException releaseFailure) {
                ex.addSuppressed(releaseFailure);
                log.warn("Kho ve se thu hoi giu cho {} khi het han", code);
            }
            throw ex;
        }
    }

    private static List<InventoryClient.HoldItem> holdItems(String refType, List<ItemInput> input) {
        Map<Long, Long> quantities = new TreeMap<>();
        for (ItemInput item : input) {
            if (item == null || item.refId() == null || item.refId() <= 0
                    || item.quantity() == null || item.quantity() <= 0) {
                throw AppException.badRequest("Hạng vé và số lượng phải hợp lệ");
            }
            long quantity = quantities.merge(item.refId(), item.quantity().longValue(), Long::sum);
            if (quantity > Integer.MAX_VALUE) {
                throw AppException.badRequest("Số lượng vé quá lớn");
            }
        }
        return quantities.entrySet().stream()
                .map(entry -> new InventoryClient.HoldItem(refType, entry.getKey(), entry.getValue().intValue()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Summary> listOf(Long userId) {
        if (userId == null) {
            throw AppException.unauthorized("Bạn cần đăng nhập");
        }
        List<Booking> rows = bookings.findByUserIdOrderByCreatedAtDesc(userId);
        Map<String, CatalogClient.ItemMeta> meta = contentOf(rows);
        return rows.stream().map(booking -> {
            CatalogClient.ItemMeta first = booking.getItems().isEmpty() ? null
                    : meta.get(refKey(booking.getBookingType(), booking.getItems().get(0).getRefId()));
            return summary(booking, first);
        }).toList();
    }

    /** One catalog call per booking type; the list still works without it. */
    private Map<String, CatalogClient.ItemMeta> contentOf(List<Booking> rows) {
        Map<String, CatalogClient.ItemMeta> out = new java.util.HashMap<>();
        for (String type : List.of("EVENT", "TOUR")) {
            List<Long> ids = rows.stream().filter(b -> type.equals(b.getBookingType()))
                    .flatMap(b -> b.getItems().stream().map(BookingItem::getRefId)).distinct().toList();
            if (ids.isEmpty()) {
                continue;
            }
            try {
                catalog.items("EVENT".equals(type) ? "TICKET" : "SCHEDULE", ids)
                        .forEach(item -> out.put(refKey(type, item.refId()), item));
            } catch (RuntimeException ex) {
                log.warn("Khong lay duoc thong tin noi dung cho danh sach don: {}", ex.getMessage());
            }
        }
        return out;
    }

    private static String refKey(String bookingType, Long refId) {
        return bookingType + ":" + refId;
    }

    @Transactional(readOnly = true)
    public Detail detail(Long userId, String code) {
        Booking booking = requireOwned(userId, code);
        return detailOf(booking);
    }

    @Transactional
    public Summary cancel(Long userId, String code) {
        if (userId == null) {
            throw AppException.unauthorized("Bạn cần đăng nhập");
        }
        Booking booking = bookings.findLockedByCodeAndUserId(code, userId)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy đơn hàng"));
        boolean confirmed = booking.getStatus() == BookingStatus.CONFIRMED;
        if (confirmed) {
            requireCancellable(booking);
        }
        if (!booking.cancel(Instant.now())) {
            return summary(booking);
        }
        if (confirmed && booking.getVoucherId() != null) {
            vouchers.releaseUsage(booking.getVoucherId());
        }
        inventory.release(code);
        publish("order.cancelled", code);
        return summary(booking);
    }

    @Transactional(readOnly = true)
    public List<InventoryClient.TicketView> tickets(Long userId, String code) {
        requireOwned(userId, code);
        return inventory.tickets(code);
    }

    @Transactional(readOnly = true)
    public InternalBooking internalGet(String code) {
        Booking booking = bookings.findByCode(code)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy đơn hàng"));
        return internalView(booking);
    }

    @Transactional(readOnly = true)
    public boolean hasPurchased(Long userId, String bookingType, List<Long> refIds) {
        if (refIds == null || refIds.isEmpty()) {
            return false;
        }
        return bookings.existsByUserIdAndBookingTypeAndStatusAndItemsRefIdIn(userId, bookingType,
                BookingStatus.CONFIRMED, refIds);
    }

    @Transactional
    public InternalBooking internalConfirm(String code, Long userId, String txnRef, String provider) {
        Booking booking = bookings.findLockedByCode(code)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy đơn hàng"));
        if (userId != null && !booking.getUserId().equals(userId)) {
            throw AppException.unauthorized("Không phải chủ đơn hàng");
        }
        try {
            if (!booking.confirm(Instant.now())) {
                return internalView(booking);
            }
        } catch (IllegalStateException ex) {
            throw AppException.conflict(ex.getMessage());
        }
        Long voucherId = booking.getVoucherId();
        if (voucherId != null && vouchers.consume(voucherId) == 0 && vouchers.existsById(voucherId)) {
            throw AppException.conflict("Mã giảm giá đã hết lượt sử dụng");
        }
        inventory.confirm(code);
        publish("order.confirmed", confirmedMessage(booking, txnRef, provider));
        notifications.sendBookingConfirmation(booking.getContactEmail(), code, booking.getPrice().totalAmount(), provider);
        log.info("Don {} da thanh toan qua {}", code, provider);
        return internalView(booking);
    }

    @Transactional(readOnly = true)
    public List<OrgBooking> organizerBookings(Long organizerId, String status, String query) {
        requireOrganizer(organizerId);
        String needle = normalize(query);
        return bookings.findDistinctByItemsOrganizerIdOrderByCreatedAtDesc(organizerId).stream()
                .filter(booking -> matchesStatus(booking, status))
                .map(booking -> orgView(booking, organizerId))
                .filter(view -> needle.isEmpty() || contains(needle, view.code(), view.contactName(),
                        view.contactEmail(), view.contactPhone(), view.itemSummary()))
                .toList();
    }

    @Transactional(readOnly = true)
    public OrgBookingDetail organizerBooking(Long organizerId, String code) {
        requireOrganizer(organizerId);
        Booking booking = bookings.findByCode(code)
                .filter(found -> found.getItems().stream().anyMatch(item -> organizerId.equals(item.getOrganizerId())))
                .orElseThrow(() -> AppException.notFound("Không tìm thấy đơn hàng"));
        List<ItemView> items = booking.getItems().stream()
                .filter(item -> organizerId.equals(item.getOrganizerId()))
                .map(BookingService::itemView)
                .toList();
        List<OrgTicket> tickets = booking.getStatus() == BookingStatus.CONFIRMED
                ? inventory.tickets(code).stream()
                        .filter(ticket -> organizerId.equals(ticket.organizerId()))
                        .map(BookingService::orgTicket)
                        .toList()
                : List.of();
        return new OrgBookingDetail(orgView(booking, organizerId), booking.getNote(), items, tickets);
    }

    @Transactional(readOnly = true)
    public List<AdminBooking> adminBookings(String status, String query) {
        String needle = normalize(query);
        return bookings.findTop300ByOrderByCreatedAtDesc().stream()
                .filter(booking -> matchesStatus(booking, status))
                .map(BookingService::adminView)
                .filter(view -> needle.isEmpty() || contains(needle, view.code(), view.contactName(),
                        view.contactEmail(), view.contactPhone(), view.itemsSummary()))
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminBookingDetail adminBooking(String code) {
        Booking booking = bookings.findByCode(code)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy đơn hàng"));
        List<OrgTicket> tickets = booking.getStatus() == BookingStatus.CONFIRMED
                ? inventory.tickets(code).stream().map(BookingService::orgTicket).toList()
                : List.of();
        return new AdminBookingDetail(adminView(booking), booking.getNote(),
                booking.getItems().stream().map(BookingService::itemView).toList(), tickets);
    }

    static OrgBooking orgView(Booking booking, Long organizerId) {
        List<BookingItem> rows = booking.getItems().stream()
                .filter(item -> organizerId.equals(item.getOrganizerId())).toList();
        BigDecimal gross = rows.stream().map(BookingItem::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        String summary = rows.stream().map(item -> item.getItemName() + " × " + item.getQuantity())
                .collect(java.util.stream.Collectors.joining(", "));
        int quantity = rows.stream().mapToInt(BookingItem::getQuantity).sum();
        return new OrgBooking(booking.getCode(), booking.getBookingType(), booking.getStatus().name(),
                booking.getContactName(), booking.getContactEmail(), booking.getContactPhone(),
                afterDiscount(gross, booking.getPrice()).setScale(2, RoundingMode.HALF_UP), quantity,
                booking.getCreatedAt(), booking.getConfirmedAt(), summary);
    }

    private static AdminBooking adminView(Booking booking) {
        BookingPrice price = booking.getPrice();
        return new AdminBooking(booking.getCode(), booking.getUserId(), booking.getBookingType(),
                booking.getStatus().name(), booking.getContactName(), booking.getContactEmail(),
                booking.getContactPhone(), price.subtotal(), price.discountAmount(), price.totalAmount(),
                booking.getCreatedAt(), booking.getConfirmedAt(), booking.getItems().stream()
                        .map(item -> item.getItemName() + " × " + item.getQuantity())
                        .collect(java.util.stream.Collectors.joining(", ")));
    }

    // The QR image stays with the customer: staff admit tickets by scanning it, not by holding a copy.
    private static OrgTicket orgTicket(InventoryClient.TicketView ticket) {
        return new OrgTicket(ticket.ticketId(), ticket.itemName(), ticket.quantity(), ticket.checkedInAt());
    }

    private static ItemView itemView(BookingItem item) {
        return new ItemView(item.getId(), item.getItemName(), item.getQuantity(), item.getUnitPrice(),
                item.getAmount());
    }

    private static void requireOrganizer(Long organizerId) {
        if (organizerId == null) {
            throw AppException.unauthorized("Bạn cần đăng nhập");
        }
    }

    private static boolean matchesStatus(Booking booking, String status) {
        return status == null || status.isBlank() || booking.getStatus().name().equalsIgnoreCase(status.trim());
    }

    private static String normalize(String query) {
        return query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean contains(String needle, String... fields) {
        for (String field : fields) {
            if (field != null && field.toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    @Transactional(readOnly = true)
    public OrgStats organizerStats(Long organizerId) {
        Set<Long> orderIds = new HashSet<>();
        BigDecimal revenue = BigDecimal.ZERO;
        long ticketsSold = 0;
        for (Booking booking : bookings.findByStatus(BookingStatus.CONFIRMED)) {
            BigDecimal gross = BigDecimal.ZERO;
            for (BookingItem item : booking.getItems()) {
                if (!item.getOrganizerId().equals(organizerId)) {
                    continue;
                }
                orderIds.add(booking.getId());
                gross = gross.add(item.getAmount());
                ticketsSold += item.getQuantity();
            }
            revenue = revenue.add(afterDiscount(gross, booking.getPrice()));
        }
        InventoryClient.OrganizerStat stock = inventory.organizerStat(organizerId);
        double fillRate = stock.quota() == 0 ? 0 : Math.round((double) stock.sold() / stock.quota() * 1000) / 1000.0;
        Map<String, Long> pending = catalog.pendingCounts(organizerId);
        return new OrgStats(revenue.setScale(2, RoundingMode.HALF_UP), orderIds.size(), ticketsSold,
                fillRate, pending.getOrDefault("pendingEvents", 0L),
                pending.getOrDefault("pendingTours", 0L));
    }

    /**
     * The organizer's share of what the customer actually paid: the voucher discount is split across
     * organizers in proportion to their part of the subtotal, so all shares add up to the admin revenue.
     */
    static BigDecimal afterDiscount(BigDecimal gross, BookingPrice price) {
        if (gross.signum() == 0 || price.subtotal().signum() == 0) {
            return BigDecimal.ZERO;
        }
        return price.totalAmount().multiply(gross).divide(price.subtotal(), 10, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public AdminStats adminStats() {
        BigDecimal revenue = bookings.findByStatus(BookingStatus.CONFIRMED).stream()
                .map(booking -> booking.getPrice().totalAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Long> counts = catalog.counts();
        return new AdminStats(identity.usersCount(), counts.getOrDefault("events", 0L),
                counts.getOrDefault("tours", 0L), bookings.count(), revenue);
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    @Transactional
    public void expireBookings() {
        Instant now = Instant.now();
        List<Booking> expired = bookings.findByStatusAndExpiresAtLessThanEqualOrderById(BookingStatus.PENDING, now);
        int count = 0;
        for (Booking booking : expired) {
            try {
                inventory.release(booking.getCode());
            } catch (RuntimeException ex) {
                // Stays PENDING and is retried on the next run without blocking the other bookings.
                log.warn("Chua het han duoc don {}: {}", booking.getCode(), ex.getMessage());
                continue;
            }
            if (booking.expire(now)) {
                publish("order.expired", booking.getCode());
                count++;
            }
        }
        if (count > 0) {
            log.info("Da het han {} don giu cho", count);
        }
    }

    // A paid booking can only be cancelled before the event/departure, unless the organizer cancelled it.
    private void requireCancellable(Booking booking) {
        String refType = "EVENT".equals(booking.getBookingType()) ? "TICKET" : "SCHEDULE";
        List<Long> refIds = booking.getItems().stream().map(BookingItem::getRefId).distinct().toList();
        List<CatalogClient.ItemMeta> metas = catalog.items(refType, refIds);
        Set<Long> found = metas.stream().map(CatalogClient.ItemMeta::refId).collect(Collectors.toSet());
        if (!found.containsAll(refIds)) {
            throw AppException.conflict("Sự kiện/tour của đơn không còn tồn tại, vui lòng liên hệ hỗ trợ để huỷ đơn");
        }
        Instant now = Instant.now();
        if (metas.stream().anyMatch(meta -> !"CANCELLED".equals(meta.status()) && hasStarted(meta, now))) {
            throw AppException.conflict("Sự kiện/lịch khởi hành đã diễn ra, không thể huỷ đơn");
        }
    }

    private static boolean hasStarted(CatalogClient.ItemMeta meta, Instant now) {
        return meta.startsAt() != null && !now.isBefore(meta.startsAt());
    }

    private Booking requireOwned(Long userId, String code) {
        if (userId == null) {
            throw AppException.unauthorized("Bạn cần đăng nhập");
        }
        return bookings.findByCodeAndUserId(code, userId)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy đơn hàng"));
    }

    private Detail detailOf(Booking booking) {
        List<ItemView> rows = booking.getItems().stream().map(BookingService::itemView).toList();
        return new Detail(booking.getCode(), booking.getBookingType(), booking.getStatus().name(),
                booking.getPrice().subtotal(), booking.getPrice().discountAmount(), booking.getPrice().totalAmount(),
                booking.getContactName(), booking.getContactEmail(), booking.getContactPhone(), booking.getNote(),
                booking.getCreatedAt(), booking.getConfirmedAt(), booking.getExpiresAt(), rows);
    }

    private Summary summary(Booking booking) {
        return summary(booking, null);
    }

    private Summary summary(Booking booking, CatalogClient.ItemMeta content) {
        return new Summary(booking.getCode(), booking.getBookingType(), booking.getStatus().name(),
                booking.getPrice().totalAmount(), booking.getCreatedAt(), booking.getExpiresAt(),
                booking.getItems().size(), booking.getItems().stream()
                        .map(item -> item.getItemName() + " × " + item.getQuantity())
                        .collect(java.util.stream.Collectors.joining(", ")),
                content == null ? null : content.contentSlug(),
                content == null ? null : content.startsAt());
    }

    private InternalBooking internalView(Booking booking) {
        return new InternalBooking(booking.getCode(), booking.getUserId(), booking.getStatus().name(),
                booking.getPrice().totalAmount(), booking.getExpiresAt(), booking.getConfirmedAt());
    }

    private Voucher resolveVoucher(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return vouchers.findByCodeIgnoreCase(code.trim())
                .orElseThrow(() -> AppException.badRequest("Mã giảm giá không tồn tại"));
    }

    private BigDecimal discountOf(Voucher voucher, BigDecimal subtotal, Instant now) {
        if (voucher == null) {
            return BigDecimal.ZERO;
        }
        try {
            return voucher.discountFor(subtotal, now);
        } catch (IllegalStateException ex) {
            throw AppException.conflict(ex.getMessage());
        }
    }

    private static String generateCode() {
        StringBuilder sb = new StringBuilder("TKT");
        for (int i = 0; i < 7; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /** JSON read by the AI service to count purchases; lists what was bought, not who bought it. */
    public static String confirmedMessage(Booking booking, String txnRef, String provider) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", booking.getCode());
        body.put("bookingType", booking.getBookingType());
        body.put("txnRef", txnRef == null ? "" : txnRef);
        body.put("provider", provider == null ? "MOCK" : provider);
        body.put("items", booking.getItems().stream()
                .map(item -> Map.of("refId", item.getRefId(), "quantity", item.getQuantity()))
                .toList());
        try {
            return JSON.writeValueAsString(body);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Khong tao duoc thong diep order.confirmed", ex);
        }
    }

    private void publish(String routingKey, String payload) {
        try {
            rabbit.convertAndSend(RabbitConfig.EXCHANGE, routingKey, payload);
        } catch (RuntimeException ex) {
            log.warn("Khong gui duoc su kien {}: {}", routingKey, ex.getMessage());
        }
    }
}
