package dev.demo.mcp;

import dev.demo.mcp.Order.Status;
import dev.demo.mcp.OrderService.RefundResult;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/** The whole MCP layer: three annotated methods over the existing service. */
@Component
public class OrderTools {

    private final OrderService orders;

    public OrderTools(OrderService orders) {
        this.orders = orders;
    }

    @McpTool(name = "find_orders", description = "List orders, newest first. Filter by customer email, status, or both.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<Order> findOrders(
            @McpToolParam(description = "Customer email, full address", required = false) String customerEmail,
            @McpToolParam(description = "Order status", required = false) Status status) {
        return orders.find(customerEmail, status);
    }

    @McpTool(name = "get_order", description = "One order with its items, total and the amount still refundable.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public OrderView getOrder(@McpToolParam(description = "Order id, e.g. A-1001") String orderId) {
        return OrderView.of(orders.get(orderId));
    }

    @McpTool(name = "refund_order", description = """
            Refund part or all of an order. Without confirm=true it only returns a preview and changes nothing. \
            Refunds that take an order above the shop's limit come back as NEEDS_HUMAN.""",
            annotations = @McpTool.McpAnnotations(destructiveHint = true, idempotentHint = false))
    public RefundResult refundOrder(
            @McpToolParam(description = "Order id, e.g. A-1001") String orderId,
            @McpToolParam(description = "Amount in EUR, e.g. 12.50") BigDecimal amountEur,
            @McpToolParam(description = "Why, in a few words; goes to the audit log") String reason,
            @McpToolParam(description = "true to do the refund, false or missing for a preview", required = false) Boolean confirm) {
        return orders.refund(orderId, amountEur, reason, Boolean.TRUE.equals(confirm));
    }

    public record OrderView(String id, String customerEmail, Status status, List<String> items,
                            BigDecimal totalEur, BigDecimal refundedEur, BigDecimal refundableEur, String placedOn) {
        static OrderView of(Order o) {
            return new OrderView(o.id(), o.customerEmail(), o.status(), o.items(), o.totalEur(), o.refundedEur(),
                    o.refundableEur(), o.placedOn().toString());
        }
    }
}
