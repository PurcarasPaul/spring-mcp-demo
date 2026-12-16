package dev.demo.mcp;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Talks to the running app over real HTTP with the official MCP Java client, the way Claude or Cursor would. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "demo.mcp-api-key=test-key")
class McpServerTest {

    @LocalServerPort
    int port;

    McpSyncClient client;

    @BeforeEach
    void connect() {
        client = McpClient.sync(HttpClientStreamableHttpTransport.builder("http://localhost:" + port).endpoint("/mcp")
                        .httpRequestCustomizer((request, method, uri, body, context) -> request.header("Authorization", "Bearer test-key"))
                        .build())
                .requestTimeout(Duration.ofSeconds(10)).build();
        client.initialize();
    }

    @AfterEach
    void close() {
        client.close();
    }

    @Test
    void listsTheThreeToolsWithSafetyHints() {
        Map<String, Tool> tools = new java.util.HashMap<>();
        client.listTools().tools().forEach(t -> tools.put(t.name(), t));

        assertThat(tools).containsOnlyKeys("find_orders", "get_order", "refund_order");
        assertThat(tools.get("get_order").annotations().readOnlyHint()).isTrue();
        assertThat(tools.get("refund_order").annotations().destructiveHint()).isTrue();
        assertThat(tools.get("refund_order").inputSchema().get("required"))
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.list(String.class))
                .containsExactlyInAnyOrder("orderId", "amountEur", "reason");
    }

    @Test
    void readsAnOrder() {
        CallToolResult result = call("get_order", Map.of("orderId", "a-1001"));

        assertThat(result.isError()).isNotEqualTo(Boolean.TRUE);
        assertThat(text(result)).contains("\"id\":\"A-1001\"", "Desk lamp", "\"refundableEur\":54.90");
    }

    @Test
    void filtersOrders() {
        String text = text(call("find_orders", Map.of("customerEmail", "mark@example.com", "status", "PAID")));

        assertThat(text).contains("A-1003").doesNotContain("A-1004", "A-1001");
    }

    @Test
    void refundPreviewsFirstThenRuns() {
        Map<String, Object> args = Map.of("orderId", "A-1003", "amountEur", 5.40, "reason", "missing pen");

        assertThat(text(call("refund_order", args))).contains("PREVIEW");
        assertThat(text(call("get_order", Map.of("orderId", "A-1003")))).contains("\"refundedEur\":0");

        var confirmed = new java.util.HashMap<>(args);
        confirmed.put("confirm", true);
        assertThat(text(call("refund_order", confirmed))).contains("REFUNDED");
        assertThat(text(call("get_order", Map.of("orderId", "A-1003")))).contains("\"refundedEur\":5.40");

        // limit comes from application.yml; unquoted YAML turned 100.00 into 100.0
        assertThat(text(call("refund_order", Map.of("orderId", "A-1002", "amountEur", 150, "reason", "broken", "confirm", true))))
                .contains("NEEDS_HUMAN", "above 100.00 EUR per order");
    }

    @Test
    void ruleBreaksComeBackAsToolErrorsTheModelCanRead() {
        CallToolResult result = call("get_order", Map.of("orderId", "Z-9"));

        assertThat(result.isError()).isTrue();
        assertThat(text(result)).contains("No order with id Z-9");
    }

    @Test
    void rejectsMissingAndWrongKeys() throws Exception {
        assertThat(statusWith("X-No-Auth", "1")).isEqualTo(401);
        assertThat(statusWith("Authorization", "Bearer wrong")).isEqualTo(401);
        assertThat(statusWith("Authorization", "test-key")).isEqualTo(401);
        assertThat(statusWith("Authorization", "Bearer test-key")).isEqualTo(200);
    }

    private int statusWith(String header, String value) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .header("Content-Type", "application/json").header("Accept", "application/json, text/event-stream").header(header, value)
                .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}")).build();

        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private CallToolResult call(String tool, Map<String, Object> args) {
        return client.callTool(new CallToolRequest(tool, args));
    }

    private static String text(CallToolResult result) {
        return result.content().stream().filter(TextContent.class::isInstance).map(c -> ((TextContent) c).text())
                .reduce("", String::concat);
    }
}
