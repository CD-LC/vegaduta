package com.agenticai.core.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A scripted OpenAI-compatible server for {@link UseCasePacksIT}: chat completions answered from
 * the system prompt and sample text, and bag-of-words embeddings. It proves the wiring, not model
 * quality.
 */
final class UseCaseMockModel {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DIMENSIONS = 384;

    private final HttpServer server;

    private UseCaseMockModel(HttpServer server) {
        this.server = server;
    }

    static UseCaseMockModel start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", UseCaseMockModel::handle);
            server.start();
            return new UseCaseMockModel(server);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        byte[] body = exchange.getRequestBody().readAllBytes();
        if (path.endsWith("/models")) {
            send(
                    exchange,
                    "application/json",
                    JSON.writeValueAsString(Map.of("data", List.of(Map.of("id", "mock-model")))));
        } else if (path.endsWith("/embeddings")) {
            embeddings(exchange, JSON.readTree(body));
        } else if (path.endsWith("/chat/completions")) {
            chat(exchange, JSON.readTree(body));
        } else {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        }
    }

    private static void embeddings(HttpExchange exchange, JsonNode request) throws IOException {
        JsonNode input = request.path("input");
        List<Map<String, Object>> data = new ArrayList<>();
        int n = input.isArray() ? input.size() : 1;
        for (int i = 0; i < n; i++) {
            String text = input.isArray() ? input.get(i).asText() : input.asText();
            double[] vector = new double[DIMENSIONS];
            vector[0] = 0.01;
            for (String word : text.toLowerCase(Locale.ROOT).split("\\W+")) {
                vector[Math.floorMod(word.hashCode(), DIMENSIONS)] += 1;
            }
            data.add(Map.of("object", "embedding", "index", i, "embedding", vector));
        }
        send(
                exchange,
                "application/json",
                JSON.writeValueAsString(
                        Map.of("object", "list", "data", data, "model", "mock-embeddings")));
    }

    private static void chat(HttpExchange exchange, JsonNode request) throws IOException {
        String reply = reply(request.path("messages"));
        Map<String, Object> usage =
                Map.of("prompt_tokens", 10, "completion_tokens", 10, "total_tokens", 20);
        Map<String, Object> message = Map.of("role", "assistant", "content", reply);
        if (request.path("stream").asBoolean()) {
            String chunk =
                    JSON.writeValueAsString(
                            Map.of(
                                    "id",
                                    "mock",
                                    "object",
                                    "chat.completion.chunk",
                                    "created",
                                    0,
                                    "model",
                                    "mock-model",
                                    "choices",
                                    List.of(
                                            Map.of(
                                                    "index",
                                                    0,
                                                    "delta",
                                                    message,
                                                    "finish_reason",
                                                    "stop")),
                                    "usage",
                                    usage));
            send(exchange, "text/event-stream", "data: " + chunk + "\n\ndata: [DONE]\n\n");
        } else {
            send(
                    exchange,
                    "application/json",
                    JSON.writeValueAsString(
                            Map.of(
                                    "id",
                                    "mock",
                                    "object",
                                    "chat.completion",
                                    "created",
                                    0,
                                    "model",
                                    "mock-model",
                                    "choices",
                                    List.of(
                                            Map.of(
                                                    "index",
                                                    0,
                                                    "message",
                                                    message,
                                                    "finish_reason",
                                                    "stop")),
                                    "usage",
                                    usage)));
        }
    }

    private static String reply(JsonNode messages) {
        StringBuilder system = new StringBuilder();
        String user = "";
        for (JsonNode m : messages) {
            if (m.path("role").asText().equals("system")) {
                system.append(m.path("content").asText());
            } else if (m.path("role").asText().equals("user")) {
                user = m.path("content").asText();
            }
        }
        String role = system.toString();
        if (role.contains("first-line support agent")) {
            return user.contains("smoking")
                    ? "A support lead will follow up.\nREASON: safety and legal threat\nNEEDS_PERSON"
                    : "Yes, switches are covered by the 2 year warranty [1].\nCAN_ANSWER";
        }
        if (role.contains("You qualify inbound leads")) {
            return user.contains("student")
                    ? "LEAD: Sam Doe, student\nQUALIFIED: NO"
                    : "LEAD: Meera Iyer, Operations Manager, Harbourline Freight\nNEED: rota rebuilt by hand\nQUALIFIED: YES";
        }
        if (role.contains("first outreach email")) {
            return "Hi Meera, could we take 15 minutes to talk about your night shift?\nThe Larkfield team";
        }
        if (role.contains("check an extracted invoice")) {
            return "PO-7001 open: yes\nRECOMMEND: APPROVE";
        }
        if (role.contains("You triage incidents")) {
            return "SEVERITY: SEV1\nPROBABLE CAUSE: a slow query exhausted the pool\nSUGGESTED ACTION: confirm, then stop the query";
        }
        if (role.contains("admissions helpdesk")) {
            return user.contains("book a campus visit")
                    ? "STATUS: NEEDS_APPROVAL\nPROPOSED ACTION: arrange a Saturday campus visit\nAn admissions officer has to approve this first."
                    : "STATUS: ANSWERED\nThe annual fee is Rs 85,000 [1].";
        }
        // The only other caller is the parameter extractor.
        if (user.contains("QPW-118")) {
            return invoice("Quill Print Works", "QPW-118", "PO-7002", 12000, 2160, 15160);
        }
        return invoice("Cedar Office Supplies", "CED-0457", "PO-7001", 4000, 720, 4720);
    }

    private static String invoice(
            String vendor, String number, String po, int subtotal, int tax, int total) {
        return "{\"vendor\":\""
                + vendor
                + "\",\"invoice_number\":\""
                + number
                + "\",\"po_number\":\""
                + po
                + "\",\"currency\":\"INR\",\"subtotal\":"
                + subtotal
                + ",\"tax\":"
                + tax
                + ",\"total\":"
                + total
                + "}";
    }

    private static void send(HttpExchange exchange, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
