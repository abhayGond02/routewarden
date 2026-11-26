import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A tiny stand-in for a company's real backend (for example FoodFast's orders service),
 * used to try the gateway locally. No dependencies; run it with:
 *
 *     java demo-backend/DemoBackend.java          (listens on http://localhost:9090)
 *     java demo-backend/DemoBackend.java 9191     (another port)
 *
 * Every request is answered with JSON describing what arrived: method, path, query,
 * headers and body. That makes it easy to see what the gateway forwarded.
 *
 * Special paths:
 *     .../slow?ms=5000    waits before answering (to test the route timeout)
 *     .../status/503      answers with that status code (to test error handling)
 */
public class DemoBackend {

    private static final AtomicLong REQUEST_COUNTER = new AtomicLong();

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 9090;
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", DemoBackend::handle);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        System.out.println("Demo backend listening on http://localhost:" + port);
    }

    private static void handle(HttpExchange exchange) throws IOException {
        try {
            URI uri = exchange.getRequestURI();
            String path = uri.getRawPath();
            String query = uri.getRawQuery();
            byte[] body = exchange.getRequestBody().readAllBytes();
            long number = REQUEST_COUNTER.incrementAndGet();

            int status = 200;
            int statusIndex = path.indexOf("/status/");
            if(statusIndex >= 0) {
                try {
                    status = Integer.parseInt(path.substring(statusIndex + "/status/".length()).replaceAll("/.*", ""));
                }
                catch(NumberFormatException ignored) {
                    status = 400;
                }
            }

            if(path.endsWith("/slow")) {
                long millis = 3000;
                if(query != null && query.startsWith("ms=")) {
                    millis = Long.parseLong(query.substring(3));
                }
                Thread.sleep(millis);
            }

            StringBuilder json = new StringBuilder();
            json.append("{\n");
            json.append("  \"service\": \"demo-backend\",\n");
            json.append("  \"requestNumber\": ").append(number).append(",\n");
            json.append("  \"method\": ").append(quote(exchange.getRequestMethod())).append(",\n");
            json.append("  \"path\": ").append(quote(path)).append(",\n");
            json.append("  \"query\": ").append(query == null ? "null" : quote(query)).append(",\n");
            json.append("  \"headers\": {");
            Map<String, List<String>> headers = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
            headers.putAll(exchange.getRequestHeaders());
            boolean first = true;
            for(Map.Entry<String, List<String>> header : headers.entrySet()) {
                json.append(first ? "\n" : ",\n");
                json.append("    ").append(quote(header.getKey())).append(": ")
                        .append(quote(String.join(", ", header.getValue())));
                first = false;
            }
            json.append("\n  },\n");
            json.append("  \"body\": ").append(quote(new String(body, StandardCharsets.UTF_8))).append("\n");
            json.append("}\n");

            byte[] response = json.toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("X-Backend-Version", "demo-1.0");
            exchange.getResponseHeaders().set("Server", "demo-backend");
            exchange.sendResponseHeaders(status, response.length);
            try(OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
            System.out.println(exchange.getRequestMethod() + " " + uri + " -> " + status);
        }
        catch(InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        finally {
            exchange.close();
        }
    }

    private static String quote(String value) {
        StringBuilder out = new StringBuilder("\"");
        for(char c : value.toCharArray()) {
            switch(c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if(c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    }
                    else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
