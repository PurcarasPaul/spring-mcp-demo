package dev.demo.mcp;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderServiceTest {

    private final OrderService service = new OrderService(new BigDecimal("100.00"));

    @Test
    void previewChangesNothing() {
        var result = service.refund("A-1001", new BigDecimal("10.00"), "late delivery", false);

        assertThat(result.outcome()).isEqualTo("PREVIEW");
        assertThat(service.get("A-1001").refundedEur()).isEqualByComparingTo("0");
    }

    @Test
    void confirmedRefundIsRecordedAndCapsTheNextOne() {
        service.refund("A-1001", new BigDecimal("50.00"), "damaged lamp", true);

        assertThat(service.get("A-1001").refundableEur()).isEqualByComparingTo("4.90");
        assertThatThrownBy(() -> service.refund("A-1001", new BigDecimal("5.00"), "again", false))
                .hasMessageContaining("only 4.90 EUR left");
    }

    @Test
    void aboveTheLimitGoesToAHumanEvenWithConfirm() {
        var result = service.refund("A-1002", new BigDecimal("150.00"), "chair broken", true);

        assertThat(result.outcome()).isEqualTo("NEEDS_HUMAN");
        assertThat(service.get("A-1002").refundedEur()).isEqualByComparingTo("0");
    }

    @Test
    void theLimitCountsEarlierRefundsOnTheSameOrder() {
        assertThat(service.refund("A-1002", new BigDecimal("100.00"), "late", true).outcome()).isEqualTo("REFUNDED");

        assertThat(service.refund("A-1002", new BigDecimal("0.01"), "again", true).outcome()).isEqualTo("NEEDS_HUMAN");
        assertThat(service.get("A-1002").refundedEur()).isEqualByComparingTo("100");
    }

    @Test
    void trailingZerosAreFineAndHugeExponentsAreRejected() {
        assertThat(service.refund("A-1001", new BigDecimal("5.400"), "x", false).amountEur()).isEqualTo(new BigDecimal("5.40"));
        assertThatThrownBy(() -> service.refund("A-1001", new BigDecimal("1E+999999999"), "x", true)).hasMessageContaining("only 54.90");
    }

    @Test
    void unpaidAndCancelledOrdersCannotBeRefunded() {
        assertThatThrownBy(() -> service.refund("A-1004", new BigDecimal("1.00"), "x", false)).hasMessageContaining("PENDING");
        assertThatThrownBy(() -> service.refund("A-1005", new BigDecimal("1.00"), "x", false)).hasMessageContaining("CANCELLED");
    }

    @Test
    void rejectsBadInput() {
        assertThatThrownBy(() -> service.refund("A-1001", new BigDecimal("-1"), "x", false)).hasMessageContaining("positive");
        assertThatThrownBy(() -> service.refund("A-1001", new BigDecimal("1.001"), "x", false)).hasMessageContaining("2 decimals");
        assertThatThrownBy(() -> service.refund("A-1001", BigDecimal.ONE, " ", false)).hasMessageContaining("reason");
        assertThatThrownBy(() -> service.refund("A-1001", BigDecimal.ONE, "x".repeat(201), false)).hasMessageContaining("200");
        assertThatThrownBy(() -> service.get("NOPE")).hasMessageContaining("No order");
    }

    @Test
    void findsByCustomerAndStatus() {
        assertThat(service.find("ANA@example.com", null)).extracting(Order::id).containsExactly("A-1002", "A-1001");
        assertThat(service.find(null, Order.Status.PAID)).extracting(Order::id).containsExactly("A-1003");
    }
}
