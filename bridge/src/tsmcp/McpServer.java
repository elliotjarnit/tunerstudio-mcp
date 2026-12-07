package tsmcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class McpServer {
    static final String SERVER_NAME = "tunerstudio-mcp";
    static final String SERVER_VERSION = "0.1.0";
    private static final List<String> PROTOCOLS = Arrays.asList("2025-06-18", "2025-03-26", "2024-11-05");
    private static final Gson GSON = new GsonBuilder().serializeNulls().serializeSpecialFloatingPointValues().disableHtmlEscaping().create();

    private final Config config;
    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final String instructions;
    private HttpServer http;

    public McpServer(Config config, String instructions) {
        this.config = config;
        this.instructions = instructions;
    }

    public void add(Tool t) {
        tools.put(t.name, t);
    }

    public int toolCount() {
        return tools.size();
    }

    public void start() throws Exception {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getByName(config.bind), config.port), 16);
        AtomicInteger n = new AtomicInteger();
        http.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "tsmcp-http-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }));
        http.createContext("/mcp", this::handle);
        http.createContext("/health", ex -> send(ex, 200, "{\"ok\":true,\"server\":\"" + SERVER_NAME + "\"}"));
        http.start();
    }

    public void stop() {
        if (http != null) {
            http.stop(0);
        }
    }

    private void handle(HttpExchange ex) {
        try {
            if (!allowed(ex)) {
                send(ex, 403, "{\"error\":\"forbidden\"}");
                return;
            }
            if (!"POST".equals(ex.getRequestMethod())) {
                ex.getResponseHeaders().set("Allow", "POST");
                send(ex, 405, "{\"error\":\"POST only\"}");
                return;
            }
            String body = new String(readAll(ex.getRequestBody()), StandardCharsets.UTF_8);
            JsonElement in;
            try {
                in = JsonParser.parseString(body);
            } catch (Exception e) {
                send(ex, 400, GSON.toJson(error(JsonNull.INSTANCE, -32700, "Parse error")));
                return;
            }
            JsonElement out;
            if (in.isJsonArray()) {
                JsonArray replies = new JsonArray();
                for (JsonElement one : in.getAsJsonArray()) {
                    JsonObject r = dispatch(one);
                    if (r != null) {
                        replies.add(r);
                    }
                }
                out = replies.size() == 0 ? null : replies;
            } else {
                out = dispatch(in);
            }
            if (out == null) {
                ex.sendResponseHeaders(202, -1);
                ex.close();
            } else {
                send(ex, 200, GSON.toJson(out));
            }
        } catch (Throwable t) {
            t.printStackTrace();
            try {
                send(ex, 500, "{\"error\":\"internal\"}");
            } catch (Exception ignored) {
            }
        }
    }

    private boolean allowed(HttpExchange ex) {
        String host = ex.getRequestHeaders().getFirst("Host");
        if (host == null || !isLocalHost(stripPort(host))) {
            return false;
        }
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin != null) {
            String o = origin.replaceFirst("^https?://", "");
            if (!isLocalHost(stripPort(o))) {
                return false;
            }
        }
        if (!config.token.isEmpty()) {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            return ("Bearer " + config.token).equals(auth);
        }
        return true;
    }

    private static String stripPort(String h) {
        if (h.startsWith("[")) {
            int end = h.indexOf(']');
            return end > 0 ? h.substring(0, end + 1) : h;
        }
        int colon = h.lastIndexOf(':');
        return colon > 0 ? h.substring(0, colon) : h;
    }

    private static boolean isLocalHost(String h) {
        return h.equals("localhost") || h.equals("127.0.0.1") || h.equals("[::1]");
    }

    private JsonObject dispatch(JsonElement msg) {
        if (!msg.isJsonObject()) {
            return error(JsonNull.INSTANCE, -32600, "Invalid request");
        }
        JsonObject req = msg.getAsJsonObject();
        JsonElement id = req.get("id");
        boolean notification = id == null || id.isJsonNull();
        String method = req.has("method") ? req.get("method").getAsString() : "";
        JsonObject params = req.has("params") && req.get("params").isJsonObject()
                ? req.getAsJsonObject("params") : new JsonObject();
        if (notification) {
            return null;
        }
        switch (method) {
            case "initialize":
                return result(id, initialize(params));
            case "ping":
                return result(id, new JsonObject());
            case "tools/list": {
                JsonObject r = new JsonObject();
                JsonArray list = new JsonArray();
                for (Tool t : tools.values()) {
                    list.add(t.describe());
                }
                r.add("tools", list);
                return result(id, r);
            }
            case "tools/call":
                return result(id, call(params));
            default:
                return error(id, -32601, "Method not found: " + method);
        }
    }

    private JsonObject initialize(JsonObject params) {
        String asked = params.has("protocolVersion") ? params.get("protocolVersion").getAsString() : "";
        JsonObject r = new JsonObject();
        r.addProperty("protocolVersion", PROTOCOLS.contains(asked) ? asked : PROTOCOLS.get(0));
        JsonObject caps = new JsonObject();
        JsonObject toolCaps = new JsonObject();
        toolCaps.addProperty("listChanged", false);
        caps.add("tools", toolCaps);
        r.add("capabilities", caps);
        JsonObject info = new JsonObject();
        info.addProperty("name", SERVER_NAME);
        info.addProperty("version", SERVER_VERSION);
        r.add("serverInfo", info);
        r.addProperty("instructions", instructions);
        return r;
    }

    private JsonObject call(JsonObject params) {
        String name = params.has("name") ? params.get("name").getAsString() : "";
        JsonObject args = params.has("arguments") && params.get("arguments").isJsonObject()
                ? params.getAsJsonObject("arguments") : new JsonObject();
        Tool tool = tools.get(name);
        if (tool == null) {
            return toolResult("Unknown tool: " + name, true);
        }
        if (tool.kind == Tool.Kind.WRITE && config.readOnly) {
            return toolResult("The bridge is in read-only mode (readOnly=true in " + config.dir
                    + "/config.properties). This tool changes the ECU and is disabled.", true);
        }
        try {
            JsonElement out = tool.call(args);
            return toolResult(GSON.toJson(out), false);
        } catch (ToolError e) {
            return toolResult(e.getMessage(), true);
        } catch (Throwable t) {
            t.printStackTrace();
            String m = t.getMessage();
            return toolResult("Internal error in " + name + ": " + t.getClass().getName() + (m == null ? "" : ": " + m), true);
        }
    }

    private static JsonObject toolResult(String text, boolean isError) {
        JsonObject r = new JsonObject();
        JsonArray content = new JsonArray();
        JsonObject block = new JsonObject();
        block.addProperty("type", "text");
        block.addProperty("text", text);
        content.add(block);
        r.add("content", content);
        r.addProperty("isError", isError);
        return r;
    }

    private static JsonObject result(JsonElement id, JsonObject result) {
        JsonObject r = new JsonObject();
        r.addProperty("jsonrpc", "2.0");
        r.add("id", id);
        r.add("result", result);
        return r;
    }

    private static JsonObject error(JsonElement id, int code, String message) {
        JsonObject r = new JsonObject();
        r.addProperty("jsonrpc", "2.0");
        r.add("id", id);
        JsonObject e = new JsonObject();
        e.addProperty("code", code);
        e.addProperty("message", message);
        r.add("error", e);
        return r;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static void send(HttpExchange ex, int status, String json) throws java.io.IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
