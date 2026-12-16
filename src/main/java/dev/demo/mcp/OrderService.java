package dev.demo.mcp;

import dev.demo.mcp.Order.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stands in for the service layer a real app already has. The MCP tools and the REST controller both call it,
 * so the business rules live in one place. shortcut: in-memory data, swap for the app's repository.
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    public record RefundResult(String orderId, BigDecimal amountEur, String outcome, String message) {}

    private final Map<String, Order> orders = new ConcurrentHashMap<>();
    private final BigDecimal refundLimitEur;

    public OrderService(@Value("${demo.refund-limit-eur}") BigDecimal refundLimitEur) {
        this.refundLimitEur = refundLimitEur;
        seed(new Order("A-1001", "ana@example.com", Status.DELIVERED, List.of("Desk lamp", "LED bulb x2"),
                new BigDecimal("54.90"), BigDecimal.ZERO, LocalDate.of(2026, 12, 2)));
        seed(new Order("A-1002", "ana@example.com", Status.SHIPPED, List.of("Office chair"),
                new BigDecimal("189.00"), BigDecimal.ZERO, LocalDate.of(2026, 12, 9)));
        seed(new Order("A-1003", "mark@example.com", Status.PAID, List.of("Notebook pack", "Gel pens"),
                new BigDecimal("23.40"), BigDecimal.ZERO, LocalDate.of(2026, 12, 12)));
        seed(new Order("A-1004", "mark@example.com", Status.PENDING, List.of("Monitor arm"),
                new BigDecimal("79.00"), BigDecimal.ZERO, LocalDate.of(2026, 12, 14)));
        seed(new Order("A-1005", "ioana@example.com", Status.CANCELLED, List.of("Webcam"),
                new BigDecimal("64.50"), BigDecimal.ZERO, LocalDate.of(2026, 11, 28)));
    }

    private void seed(Order order) {
        orders.put(order.id(), order);
    }

    public List<Order> find(String customerEmail, Status status) {
        return orders.values().stream()
                .filter(o -> customerEmail == null || customerEmail.isBlank() || o.customerEmail().equalsIgnoreCase(customerEmail.trim()))
                .filter(o -> status == null || o.status() == status)
                .sorted(Comparator.comparing(Order::placedOn).reversed())
                .toList();
    }

    public Order get(String id) {
        Order order = id == null ? null : orders.get(id.trim().toUpperCase(Locale.ROOT));
        if (order == null) {
            throw new IllegalArgumentException("No order with id " + id);
        }
        return order;
    }

    /** Checks every rule first; changes nothing unless confirm is true. */
    public synchronized RefundResult refund(String id, BigDecimal amountEur, String reason, boolean confirm) {
        Order order = get(id);
        if (amountEur == null || amountEur.signum() <= 0 || amountEur.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Amount must be a positive EUR value with at most 2 decimals");
        }
        if (reason == null || reason.isBlank() || reason.length() > 200) {
            throw new IllegalArgumentException("A reason of at most 200 characters is required for the audit log");
        }
        if (amountEur.compareTo(order.refundableEur()) > 0) {
            throw new IllegalArgumentException("Order " + order.id() + " (" + order.status() + ") has only "
                    + order.refundableEur() + " EUR left to refund");
        }
        amountEur = amountEur.setScale(2); // after the cap: setScale on 1E+999999999 would exhaust the heap
        // Per order, not per call: otherwise two refunds of 60 get past a limit of 100.
        if (order.refundedEur().add(amountEur).compareTo(refundLimitEur) > 0) {
            return new RefundResult(order.id(), amountEur, "NEEDS_HUMAN",
                    "Refunds above " + refundLimitEur + " EUR per order are approved in the admin panel, not by the assistant");
        }
        if (!confirm) {
            return new RefundResult(order.id(), amountEur, "PREVIEW",
                    "Would refund " + amountEur + " EUR to " + order.customerEmail() + ". Call again with confirm=true to do it.");
        }
        orders.put(order.id(), order.withRefund(amountEur));
        // The reason comes from the model: no line breaks, or it could fake extra audit lines.
        log.info("refund order={} amount={} reason={}", order.id(), amountEur, reason.replaceAll("[\\p{Cntrl}\\u2028\\u2029]", " "));
        return new RefundResult(order.id(), amountEur, "REFUNDED", "Refunded " + amountEur + " EUR to " + order.customerEmail());
    }
}
