import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class Server {
    private static final int MAX_BODY_BYTES = 1_000_000;

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/api/schedule", Server::schedule);
        server.createContext("/", Server::index);
        server.setExecutor(null);
        server.start();

        System.out.println("TaskFlow running on http://localhost:" + port);
    }

    private static void index(HttpExchange x) throws IOException {
        if (!"GET".equals(x.getRequestMethod()) && !"HEAD".equals(x.getRequestMethod())) {
            send(x, 405, "application/json", "{\"error\":\"Use GET\"}");
            return;
        }

        Path htmlPath = resolveIndexHtml();
        if (htmlPath == null) {
            send(x, 404, "application/json", "{\"error\":\"web/index.html not found\"}");
            return;
        }

        String html = Files.readString(htmlPath, StandardCharsets.UTF_8);
        send(x, 200, "text/html; charset=utf-8", html);
    }

    static void schedule(HttpExchange x) throws IOException {
        if ("OPTIONS".equals(x.getRequestMethod())) {
            Headers h = x.getResponseHeaders();
            h.add("Access-Control-Allow-Origin", "*");
            h.add("Access-Control-Allow-Methods", "POST, OPTIONS");
            h.add("Access-Control-Allow-Headers", "Content-Type");
            x.sendResponseHeaders(204, -1);
            x.close();
            return;
        }

        if (!"POST".equals(x.getRequestMethod())) {
            send(x, 405, "application/json", "{\"error\":\"Use POST\"}");
            return;
        }

        byte[] body = x.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            send(x, 413, "application/json", "{\"error\":\"Input is too large\"}");
            return;
        }

        String raw = new String(body, StandardCharsets.UTF_8).trim();
        if (raw.isEmpty()) {
            send(x, 400, "application/json", "{\"error\":\"Empty request body\"}");
            return;
        }

        try {
            // Supports either raw DSL text (matching Scheduler.parse) or {"input":"..."}
            String spec = extractInput(raw);
            List<Scheduler.Task> tasks = Scheduler.parse(spec);
            Scheduler.Result r = Scheduler.kahn(tasks);

            String json;
            if (!r.valid) {
                json = "{\"valid\":false,\"error\":\"Circular dependency detected\",\"cycle\":"
                        + toJsonStringArray(r.cycle) + "}";
            } else {
                json = "{"
                        + "\"valid\":true,"
                        + "\"duration\":" + r.duration + ","
                        + "\"order\":" + toJsonStringArray(r.order) + ","
                        + "\"criticalPath\":" + toJsonStringArray(r.criticalPath) + ","
                        + "\"start\":" + toJsonLongArray(r.start) + ","
                        + "\"finish\":" + toJsonLongArray(r.finish) + ","
                        + "\"taskChecks\":" + r.taskChecks + ","
                        + "\"edgesExamined\":" + r.edgesExamined
                        + "}";
            }
            send(x, 200, "application/json", json);
        } catch (IllegalArgumentException e) {
            send(x, 400, "application/json", "{\"valid\":false,\"error\":" + escapeJson(e.getMessage()) + "}");
        } catch (Exception e) {
            send(x, 500, "application/json", "{\"valid\":false,\"error\":" + escapeJson("Server error") + "}");
        }
    }

    private static String extractInput(String raw) {
        if (!raw.startsWith("{")) {
            return raw;
        }
        // Minimal extraction for {"input":"..."} without external JSON dependencies
        int keyIdx = raw.indexOf("\"input\"");
        if (keyIdx < 0) {
            return raw;
        }
        int colon = raw.indexOf(':', keyIdx + 7);
        int startQuote = raw.indexOf('"', colon + 1);
        if (colon < 0 || startQuote < 0) {
            throw new IllegalArgumentException("Invalid JSON payload");
        }
        StringBuilder sb = new StringBuilder();
        boolean escaping = false;
        for (int i = startQuote + 1; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (escaping) {
                switch (c) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case '\\' -> sb.append('\\');
                    case '"' -> sb.append('"');
                    default -> sb.append(c);
                }
                escaping = false;
            } else if (c == '\\') {
                escaping = true;
            } else if (c == '"') {
                return sb.toString();
            } else {
                sb.append(c);
            }
        }
        throw new IllegalArgumentException("Unterminated JSON string");
    }

    private static Path resolveIndexHtml() {
        Path direct = Path.of("web/index.html");
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        Path parent = Path.of("../web/index.html");
        if (Files.isRegularFile(parent)) {
            return parent;
        }
        return null;
    }

    private static void send(HttpExchange x, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        Headers h = x.getResponseHeaders();
        h.set("Content-Type", contentType);
        h.set("Access-Control-Allow-Origin", "*");
        x.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = x.getResponseBody()) {
            os.write(bytes);
        }
        x.close();
    }

    private static String toJsonStringArray(List<String> items) {
        if (items == null) return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(escapeJson(items.get(i)));
        }
        return sb.append(']').toString();
    }

    private static String toJsonLongArray(long[] arr) {
        if (arr == null) return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(arr[i]);
        }
        return sb.append(']').toString();
    }

    private static String escapeJson(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}