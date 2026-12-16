package dev.demo.mcp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record Order(String id, String customerEmail, Status status, List<String> items,
                    BigDecimal totalEur, BigDecimal refundedEur, LocalDate placedOn) {

    public enum Status { PENDING, PAID, SHIPPED, DELIVERED, CANCELLED }

    public BigDecimal refundableEur() {
        return status == Status.PENDING || status == Status.CANCELLED ? BigDecimal.ZERO : totalEur.subtract(refundedEur);
    }

    Order withRefund(BigDecimal amount) {
        return new Order(id, customerEmail, status, items, totalEur, refundedEur.add(amount), placedOn);
    }
}
