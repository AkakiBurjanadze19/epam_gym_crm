package com.epam_final_project.component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stand-in for the trainer workload service's summary API: a JDK HTTP server on a free local port that answers
 * {@code GET /api/trainer-workload/summary/{username}[/{year}]} from summaries set by the scenario, records
 * every request it gets, and can be told to fail (an HTTP error status, or a dropped connection).
 */
final class WorkloadServiceStub {

    private static final String SUMMARY_PATH = "/api/trainer-workload/summary/";

    record RecordedRequest(String path, String authorization, String transactionId) {
    }

    private final HttpServer server;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    /** username → year → month → minutes */
    private final Map<String, TreeMap<Integer, TreeMap<Integer, Integer>>> summaries = new ConcurrentHashMap<>();
    private final Map<String, String[]> names = new ConcurrentHashMap<>();
    private volatile int failureStatus;
    private volatile boolean dropConnections;

    private WorkloadServiceStub(HttpServer server) {
        this.server = server;
    }

    static WorkloadServiceStub start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            WorkloadServiceStub stub = new WorkloadServiceStub(server);
            server.createContext("/", stub::handle);
            server.start();
            return stub;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void reset() {
        requests.clear();
        summaries.clear();
        names.clear();
        failureStatus = 0;
        dropConnections = false;
    }

    void addMinutes(String username, String firstName, String lastName, int year, int month, int minutes) {
        names.put(username, new String[]{firstName, lastName});
        summaries.computeIfAbsent(username, u -> new TreeMap<>())
                .computeIfAbsent(year, y -> new TreeMap<>())
                .merge(month, minutes, Integer::sum);
    }

    void failWithStatus(int status) {
        this.failureStatus = status;
    }

    void dropConnections() {
        this.dropConnections = true;
    }

    List<RecordedRequest> requests() {
        return List.copyOf(requests);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        requests.add(new RecordedRequest(path, exchange.getRequestHeaders().getFirst("Authorization"),
                exchange.getRequestHeaders().getFirst("X-Transaction-ID")));
        if (dropConnections) {
            exchange.close(); // no status line at all: the client sees a broken connection
            return;
        }
        if (failureStatus != 0) {
            respond(exchange, failureStatus, "{\"status\":" + failureStatus + ",\"message\":\"stub failure\"}");
            return;
        }
        if (!"GET".equals(exchange.getRequestMethod()) || !path.startsWith(SUMMARY_PATH)) {
            respond(exchange, 404, "{\"status\":404}");
            return;
        }
        String[] segments = path.substring(SUMMARY_PATH.length()).split("/");
        Integer year = segments.length > 1 ? Integer.valueOf(segments[1]) : null;
        respond(exchange, 200, objectMapper.writeValueAsString(summary(segments[0], year)));
    }

    /** The JSON shape of the real service's TrainerMonthlySummaryResponseDto. */
    private Map<String, Object> summary(String username, Integer onlyYear) {
        String[] trainerNames = names.getOrDefault(username, new String[]{"", ""});
        List<Map<String, Object>> years = new ArrayList<>();
        summaries.getOrDefault(username, new TreeMap<>()).forEach((year, months) -> {
            if (onlyYear == null || onlyYear.equals(year)) {
                List<Map<String, Object>> monthList = new ArrayList<>();
                months.forEach((month, minutes) -> monthList.add(Map.of("month", month,
                        "trainingSummaryDuration", minutes)));
                years.add(Map.of("year", year, "monthlySummaries", monthList));
            }
        });
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("trainerUsername", username);
        summary.put("trainerFirstName", trainerNames[0]);
        summary.put("trainerLastName", trainerNames[1]);
        summary.put("trainerStatus", names.containsKey(username));
        summary.put("yearlySummaries", years);
        return summary;
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
