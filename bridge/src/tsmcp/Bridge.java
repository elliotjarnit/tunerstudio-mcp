package tsmcp;

import com.google.gson.JsonObject;

public final class Bridge {
    static Config config;
    static McpServer server;
    static Audit audit;
    static final ChannelHub hub = new ChannelHub();
    static volatile String startError;
    static volatile boolean versionOk;
    private static boolean attempted;

    private static final String INSTRUCTIONS = String.join("\n",
            "This server runs inside TunerStudio and controls a real engine controller (Megasquirt).",
            "Call get_status first: it says whether the ECU is online, what project is open, and what this bridge may do.",
            "Finding things: search_settings finds settings, tables, curves, dialogs and live channels by name, label or help text;",
            "list_menus and get_dialog show them the way the TunerStudio menus do.",
            "Writes (set_setting, set_table) change the tune immediately. While online they are sent to the controller's RAM",
            "within a fraction of a second and affect the running engine, but are lost at power-off until you call burn.",
            "Before changing anything: read the current value and its limits, change one thing at a time in small steps,",
            "and watch the result with read_channels or sample_channels. Never guess a setting name or an option string.",
            "A restore point is saved automatically before the first write of a session; create_restore_point saves another.",
            "undo reverts the most recent edit. Controller commands and tune loading can move actuators or rewrite the",
            "whole tune: only use them when the user has asked for that specific action.",
            "Table cells are addressed as row = Y-axis bin index, col = X-axis bin index, both zero-based.",
            "If get_status lists open_dialogs, TunerStudio is waiting for an answer (often its Difference Report after",
            "reconnecting with offline edits). Tell the user, or read it with get_open_dialogs; do not choose for them.");

    private Bridge() {
    }

    static synchronized void ensureStarted() {
        if (attempted || System.getProperty("tsmcp.started") != null) {
            return;
        }
        attempted = true;
        System.setProperty("tsmcp.started", "1");
        try {
            config = Config.load();
            audit = new Audit(config.dir);
            String found;
            try {
                found = Ts.version();
            } catch (Throwable t) {
                found = "unknown (" + t.getClass().getSimpleName() + ")";
            }
            versionOk = Ts.SUPPORTED_VERSION.equals(found);
            server = new McpServer(config, INSTRUCTIONS);
            if (versionOk) {
                ReadTools.register(server);
                WriteTools.register(server);
                LogTools.register(server);
                UiTools.register(server);
            } else {
                final String foundVersion = found;
                server.add(new Tool("get_status", Tool.Kind.READ,
                        "Reports why the bridge is not serving TunerStudio tools.").handler(a -> {
                            JsonObject o = new JsonObject();
                            o.addProperty("error", "This bridge was built for TunerStudio " + Ts.SUPPORTED_VERSION
                                    + " but is running inside " + foundVersion
                                    + ". Its internal bindings are version-specific, so all tools are disabled.");
                            return o;
                        }));
            }
            server.start();
            System.out.println("tsmcp: MCP bridge listening on http://" + config.bind + ":" + config.port + "/mcp ("
                    + server.toolCount() + " tools, readOnly=" + config.readOnly + ", TunerStudio " + found + ")");
        } catch (Throwable t) {
            startError = String.valueOf(t);
            System.out.println("tsmcp: failed to start MCP bridge: " + t);
            t.printStackTrace();
        }
    }

    static String statusText() {
        if (startError != null) {
            return "MCP bridge failed to start:\n" + startError;
        }
        if (config == null || server == null) {
            return "MCP bridge was started by an earlier load of this plugin and is still running.\n"
                    + "Restart TunerStudio to pick up a newly installed version.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("MCP bridge ").append(McpServer.SERVER_VERSION).append(" is running.\n\n");
        sb.append("Endpoint:  http://").append(config.bind).append(':').append(config.port).append("/mcp\n");
        sb.append("Tools:     ").append(server.toolCount()).append('\n');
        sb.append("Mode:      ").append(config.readOnly ? "read-only" : "read and write").append('\n');
        if (!versionOk) {
            sb.append("\nThis TunerStudio version is not supported; tools are disabled.\n");
        }
        sb.append("\nSettings:  ").append(config.dir).append("/config.properties\n");
        sb.append("Change log: ").append(audit.file()).append('\n');
        return sb.toString();
    }
}
