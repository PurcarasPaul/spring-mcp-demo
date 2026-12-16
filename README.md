# spring-mcp-demo

A small Spring Boot order service that AI assistants (Claude, Cursor, any MCP client) can use through the
Model Context Protocol. The point of the demo: you don't rewrite your app to make it AI-ready. You add one
starter and one class of annotated methods next to the service layer you already have.

- Spring Boot 4.2, Spring AI 2.1 (`spring-ai-starter-mcp-server-webmvc`), Java 21
- MCP over HTTP at `/mcp` (stateless Streamable HTTP), next to the normal REST API at `/api/orders`
- Bearer key on `/mcp`. The REST API is left open because this is demo data; a real app keeps its own security there
- 14 tests, 6 of them end to end through the official MCP Java client over real HTTP

## The three tools

| Tool | What it does | Safety |
|---|---|---|
| `find_orders` | Orders by customer email and/or status, newest first | read-only hint |
| `get_order` | One order with items, total and what's still refundable | read-only hint |
| `refund_order` | Partial or full refund | preview unless `confirm=true`; once an order's refunds would pass the shop's limit, it returns `NEEDS_HUMAN` and changes nothing |

The refund rules live in `OrderService`, not in the tool, so the REST API and the assistant can't drift
apart. When a rule says no (unknown order, too much, wrong status), the assistant gets a tool error with
the reason in plain words and can explain it to the user.

## Run it

```bash
./mvnw test                      # 14 tests
MCP_API_KEY=pick-a-long-key ./mvnw spring-boot:run
```

There is no default key: without `MCP_API_KEY` the app refuses to start.

### Connect Claude Code

```bash
claude mcp add --transport http orders http://localhost:8080/mcp \
  --header "Authorization: Bearer pick-a-long-key"
```

Then ask: "What did ana@example.com order, and can we refund 20 euros on the lamp?" The assistant calls
`find_orders`, then `refund_order` without `confirm` and shows you the preview before anything moves.

### Or poke it with curl

```bash
curl -s localhost:8080/mcp -H "Authorization: Bearer pick-a-long-key" \
  -H "Content-Type: application/json" -H "Accept: application/json, text/event-stream" \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"get_order","arguments":{"orderId":"A-1001"}}}'
```

## Where the code is

| File | Lines that matter |
|---|---|
| `OrderTools.java` | the whole MCP layer: three `@McpTool` methods |
| `OrderService.java` | the business rules both front doors use |
| `McpApiKeyFilter.java` | the key check on `/mcp` |
| `application.yml` | protocol, server name, instructions for the assistant, refund limit |
| `McpServerTest.java` | connects as a real MCP client and calls every tool |

## Taking this to a real app

- Replace the in-memory map in `OrderService` with your repository. The tools don't change.
- One shared key is fine for an internal tool. For several users, put `/mcp` behind Spring Security as an
  OAuth 2.1 resource server so each call runs as a real user with their own permissions.
- Write tools should keep the preview/confirm pattern and a hard limit on the server side. The model's
  good behaviour is not a control.
- Log every write call with who, what and why. Here it's a log line with what and why, because one shared
  key can't tell users apart; in production, write all three to your audit table.

All data in this repo is made up. MIT licensed.
