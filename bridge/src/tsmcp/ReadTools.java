package tsmcp;

import com.efiAnalytics.plugin.ecu.UiCurve;
import com.efiAnalytics.plugin.ecu.UiTable;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class ReadTools {
    private ReadTools() {
    }

    static void register(McpServer s) {
        s.add(new Tool("get_status", Tool.Kind.READ,
                "Overview of TunerStudio and the ECU: version, open project, firmware, whether the ECU is online, "
                        + "unburned changes, datalog state, and what this bridge is allowed to do. Call this first.")
                .handler(a -> status()));

        s.add(new Tool("search_settings", Tool.Kind.READ,
                "Find settings, tables, curves, dialogs and live channels by words in their name, label or help text. "
                        + "All words must match. Returns names to use with the other tools.")
                .strReq("query", "Words to look for, e.g. 'idle target rpm' or 'injector dead time'.")
                .integer("limit", "Maximum results per kind (default 15).")
                .handler(ReadTools::search));

        s.add(new Tool("list_settings", Tool.Kind.READ,
                "List settings (ECU constants and PC variables) with their current values. Filter by dialog, page or type; "
                        + "results are paged. Arrays show their shape only; read them with get_settings, get_table or get_curve.")
                .str("dialog", "Only settings shown on this dialog (name from list_menus or search_settings).")
                .integer("page", "Only settings stored on this controller page (1-based); 0 for PC-only variables.")
                .str("type", "Only this type: scalar, bits, array or string.")
                .integer("offset", "Skip this many results (default 0).")
                .integer("limit", "Maximum results (default 100, at most 500).")
                .handler(ReadTools::listSettings));

        s.add(new Tool("get_settings", Tool.Kind.READ,
                "Full detail for one or more settings: current value, units, limits, valid options, help text, where it "
                        + "appears in the menus, and whether TunerStudio would currently let the user edit it.")
                .strList("names", "Setting names, exactly as returned by search_settings or list_settings.", true)
                .handler(ReadTools::getSettings));

        s.add(new Tool("list_menus", Tool.Kind.READ,
                "The TunerStudio menu tree from the ECU definition. Each item's 'target' names a dialog, table or curve.")
                .bool("include_hidden", "Also include items hidden by the current configuration (default false).")
                .handler(a -> {
                    JsonObject o = new JsonObject();
                    o.add("menus", Ts.menus(Ts.cfg(), Args.bool(a, "include_hidden", false)));
                    return o;
                }));

        s.add(new Tool("get_dialog", Tool.Kind.READ,
                "A settings dialog as the user sees it: field labels, the setting behind each field, current values, "
                        + "enabled state, command buttons, and nested panels.")
                .strReq("name", "Dialog name (a menu item's 'target').")
                .integer("depth", "How many levels of nested panels to expand (default 2).")
                .handler(a -> {
                    G.R c = Ts.cfg();
                    return Ts.describePanel(c, Ts.panel(c, Args.strReq(a, "name")), Args.integer(a, "depth", 2));
                }));

        s.add(new Tool("list_tables", Tool.Kind.READ,
                "All 3D tables (VE, spark, AFR targets and so on) with their axis and value settings.")
                .handler(a -> listTables()));

        s.add(new Tool("get_table", Tool.Kind.READ,
                "A table's axis bins and cell values, plus where the engine is operating on it right now when online. "
                        + "Rows are Y-axis bins and columns are X-axis bins, in bin order.")
                .strReq("name", "Table name from list_tables (or the name of its value setting).")
                .handler(ReadTools::getTable));

        s.add(new Tool("list_curves", Tool.Kind.READ, "All 2D curves (warmup enrichment, idle targets and so on).")
                .handler(a -> listCurves()));

        s.add(new Tool("get_curve", Tool.Kind.READ, "A curve's X and Y values with units.")
                .strReq("name", "Curve name from list_curves.")
                .handler(ReadTools::getCurve));

        s.add(new Tool("list_channels", Tool.Kind.READ,
                "Live data channels (RPM, MAP, AFR, coolant temperature and so on) with units. "
                        + "'active' channels are ones TunerStudio is already fetching.")
                .str("query", "Only channels whose name contains this text.")
                .bool("active_only", "Only channels currently being fetched (default false).")
                .handler(ReadTools::listChannels));

        s.add(new Tool("read_channels", Tool.Kind.READ,
                "Current values of live channels. Naming a channel subscribes to it so later reads stay fresh. "
                        + "With no names, returns every channel TunerStudio is already fetching.")
                .strList("names", "Channel names from list_channels.", false)
                .handler(ReadTools::readChannels));

        s.add(new Tool("sample_channels", Tool.Kind.READ,
                "Watch live channels for a period and return min, max, mean and last for each, optionally with the "
                        + "time series. Use this to see the effect of a change or to judge stability.")
                .strList("names", "Channel names from list_channels.", true)
                .num("duration_s", "How long to watch, in seconds (default 3, at most 60).")
                .integer("interval_ms", "Sampling interval in milliseconds (default 100, at least 20).")
                .bool("include_series", "Also return the samples themselves (default false).")
                .handler(ReadTools::sampleChannels));

        s.add(new Tool("evaluate_expression", Tool.Kind.READ,
                "Evaluate an expression in ECU-definition syntax over setting names and live channel names, "
                        + "e.g. 'rpm > 3000 && tps < 5' or 'reqFuel * 2'.")
                .strReq("expression", "The expression.")
                .handler(a -> {
                    JsonObject o = new JsonObject();
                    try {
                        o.add("value", Json.num(Ts.evaluate(Ts.cfg(), Args.strReq(a, "expression")), 6));
                    } catch (ToolError e) {
                        throw e;
                    } catch (Exception e) {
                        throw new ToolError("Could not evaluate: " + e.getMessage());
                    }
                    return o;
                }));

        s.add(new Tool("list_controller_commands", Tool.Kind.READ,
                "Named commands the firmware accepts (test modes, injector and coil tests, resets). "
                        + "Dialogs that use them list them as command buttons in get_dialog.")
                .str("query", "Only commands whose name or label contains this text.")
                .handler(a -> {
                    String q = Args.str(a, "query", "").toLowerCase(Locale.ROOT);
                    JsonArray out = new JsonArray();
                    for (Map.Entry<String, String> e : Ts.controllerCommands(Ts.cfg()).entrySet()) {
                        if (!q.isEmpty() && !(e.getKey() + " " + e.getValue()).toLowerCase(Locale.ROOT).contains(q)) {
                            continue;
                        }
                        JsonObject o = new JsonObject();
                        o.addProperty("name", e.getKey());
                        if (!e.getValue().isEmpty()) {
                            o.addProperty("label", e.getValue());
                        }
                        out.add(o);
                    }
                    JsonObject o = new JsonObject();
                    o.add("commands", out);
                    return o;
                }));
        if (Boolean.getBoolean("tsmcp.debug")) {
            s.add(new Tool("debug_dump_pages", Tool.Kind.READ, "Raw page bytes of the working tune, as hex per page.")
                    .handler(a -> Ts.pageDump(Ts.cfg())));
        }
    }

    static JsonObject status() {
        JsonObject o = new JsonObject();
        JsonObject bridge = new JsonObject();
        bridge.addProperty("version", McpServer.SERVER_VERSION);
        bridge.addProperty("read_only", Bridge.config.readOnly);
        bridge.addProperty("controller_commands_allowed", Bridge.config.allowControllerCommands && !Bridge.config.readOnly);
        bridge.addProperty("tune_load_allowed", Bridge.config.allowTuneLoad && !Bridge.config.readOnly);
        bridge.addProperty("raw_commands_allowed", Bridge.config.allowRawCommands && !Bridge.config.readOnly);
        o.add("bridge", bridge);
        JsonObject ts = new JsonObject();
        ts.addProperty("product", Ts.product());
        ts.addProperty("version", Ts.version());
        o.add("tunerstudio", ts);
        o.add("project", Ts.projectInfo());
        com.google.gson.JsonArray dialogs = UiTools.openDialogTitles();
        if (dialogs.size() > 0) {
            o.add("open_dialogs", dialogs);
        }
        G.R c;
        try {
            c = Ts.cfg();
        } catch (ToolError e) {
            o.addProperty("ecu", "No project is open.");
            return o;
        }
        JsonObject ecu = new JsonObject();
        ecu.addProperty("configuration", Ts.configName(c));
        ecu.addProperty("signature", Ts.signature(c));
        String fw = Ts.firmware(c);
        if (fw != null && !fw.isEmpty()) {
            ecu.addProperty("firmware", fw);
        }
        boolean online = Ts.online(c);
        ecu.addProperty("online", online);
        if (online) {
            ecu.addProperty("writes_queued", Ts.writesQueued(c));
            ecu.addProperty("unburned_changes", Ts.unburned(c));
        }
        ecu.addProperty("settings", Ts.settingNames(c).length);
        ecu.addProperty("channels", Ts.channels(c).size());
        ecu.addProperty("tables", Ts.tables(c).size());
        o.add("ecu", ecu);
        JsonObject log = new JsonObject();
        boolean logging = Ts.logging();
        log.addProperty("active", logging);
        if (logging) {
            log.addProperty("file", Ts.logFile());
        }
        o.add("datalog", log);
        return o;
    }

    private static String[] words(String q) {
        String t = q.toLowerCase(Locale.ROOT).trim();
        return t.isEmpty() ? new String[0] : t.split("\\s+");
    }

    private static int score(String[] words, String name, String label, String extra) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String l = label == null ? "" : label.toLowerCase(Locale.ROOT);
        String x = extra == null ? "" : extra.toLowerCase(Locale.ROOT);
        int total = 0;
        for (String w : words) {
            if (n.contains(w)) {
                total += n.equals(w) ? 12 : 6;
            } else if (l.contains(w)) {
                total += 4;
            } else if (x.contains(w)) {
                total += 1;
            } else {
                return 0;
            }
        }
        return total;
    }

    private static final class Hit {
        final int score;
        final JsonObject json;

        Hit(int score, JsonObject json) {
            this.score = score;
            this.json = json;
        }
    }

    private static JsonArray top(List<Hit> hits, int limit) {
        hits.sort(Comparator.comparingInt((Hit h) -> -h.score));
        JsonArray out = new JsonArray();
        for (int i = 0; i < hits.size() && i < limit; i++) {
            out.add(hits.get(i).json);
        }
        return out;
    }

    private static JsonObject search(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        String[] words = words(Args.strReq(a, "query"));
        int limit = Math.max(1, Math.min(Args.integer(a, "limit", 15), 100));
        Ts.UiIndex idx = Ts.uiIndex(c);

        List<Hit> settings = new ArrayList<>();
        for (String name : Ts.settingNames(c)) {
            Ts.UiIndex.Field f = idx.fields.get(name);
            String label = f == null ? "" : f.label;
            String extra = (f == null ? "" : f.dialogTitle + " ") + String.valueOf(Ts.help(c, name));
            int sc = score(words, name, label, extra);
            if (sc > 0) {
                G.aM m = Ts.settingOrNull(c, name);
                if (m == null) {
                    continue;
                }
                JsonObject o = Ts.describeSetting(c, m, false);
                if (f != null && f.dialogTitle != null && !f.dialogTitle.isEmpty()) {
                    o.addProperty("dialog_title", f.dialogTitle);
                }
                settings.add(new Hit(sc + (f != null ? 2 : 0), o));
            }
        }
        List<Hit> panels = new ArrayList<>();
        for (G.bv p : Ts.allPanels(c)) {
            String title = Ts.panelTitle(p);
            int sc = score(words, Ts.name(p), title, "");
            if (sc > 0 && !title.isEmpty()) {
                JsonObject o = new JsonObject();
                o.addProperty("name", Ts.name(p));
                o.addProperty("kind", Ts.panelKind(p));
                o.addProperty("title", title);
                panels.add(new Hit(sc, o));
            }
        }
        List<Hit> channels = new ArrayList<>();
        for (G.aH h : Ts.channels(c)) {
            int sc = score(words, Ts.name(h), "", "");
            if (sc > 0) {
                channels.add(new Hit(sc, Ts.describeChannel(h)));
            }
        }
        JsonObject o = new JsonObject();
        o.addProperty("settings_matched", settings.size());
        o.add("settings", top(settings, limit));
        o.add("dialogs_tables_curves", top(panels, limit));
        o.add("channels", top(channels, limit));
        return o;
    }

    private static JsonObject listSettings(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        String dialog = Args.str(a, "dialog", null);
        int page = Args.integer(a, "page", -1);
        String type = Args.str(a, "type", null);
        int offset = Math.max(0, Args.integer(a, "offset", 0));
        int limit = Math.max(1, Math.min(Args.integer(a, "limit", 100), 500));
        List<String> names;
        if (dialog != null) {
            names = Ts.panelSettings(Ts.panel(c, dialog));
        } else {
            names = new ArrayList<>(Arrays.asList(Ts.settingNames(c)));
        }
        JsonArray out = new JsonArray();
        int matched = 0;
        for (String name : names) {
            G.aM m = Ts.settingOrNull(c, name);
            if (m == null) {
                continue;
            }
            if (type != null && !type.equals(Ts.settingClass(m))) {
                continue;
            }
            if (page >= 0 && Ts.page(m) != page) {
                continue;
            }
            if (matched >= offset && out.size() < limit) {
                out.add(Ts.describeSetting(c, m, false));
            }
            matched++;
        }
        JsonObject o = new JsonObject();
        o.addProperty("total", matched);
        o.addProperty("offset", offset);
        o.add("settings", out);
        return o;
    }

    private static JsonObject getSettings(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        List<String> names = Args.strList(a, "names");
        if (names.isEmpty()) {
            throw new ToolError("Give at least one setting name in 'names'.");
        }
        JsonArray out = new JsonArray();
        for (String name : names) {
            out.add(Ts.describeSetting(c, Ts.setting(c, name), true));
        }
        JsonObject o = new JsonObject();
        o.add("settings", out);
        return o;
    }

    private static JsonObject listTables() throws Exception {
        G.R c = Ts.cfg();
        JsonArray out = new JsonArray();
        for (G.be t : Ts.tables(c)) {
            UiTable v = Ts.tableView(t);
            JsonObject o = new JsonObject();
            o.addProperty("name", Ts.name(t));
            String title = Ts.panelTitle(t);
            if (!title.isEmpty()) {
                o.addProperty("title", title);
            }
            o.addProperty("values", v.getZParameterName());
            o.addProperty("x_bins", v.getXParameterName());
            o.addProperty("y_bins", v.getYParameterName());
            o.addProperty("x_channel", v.getXOutputChannel());
            o.addProperty("y_channel", v.getYOutputChannel());
            out.add(o);
        }
        JsonObject o = new JsonObject();
        o.add("tables", out);
        return o;
    }

    static JsonObject axis(G.R c, String setting, String channel) throws Exception {
        JsonObject o = new JsonObject();
        o.addProperty("setting", setting);
        G.aM m = Ts.setting(c, setting);
        String units = Ts.units(m);
        if (!units.isEmpty()) {
            o.addProperty("units", units);
        }
        if (channel != null && !channel.isEmpty()) {
            o.addProperty("channel", channel);
        }
        o.add("bins", Ts.value(c, m));
        return o;
    }

    private static JsonObject getTable(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        G.be t = Ts.table(c, Args.strReq(a, "name"));
        UiTable v = Ts.tableView(t);
        JsonObject o = new JsonObject();
        o.addProperty("name", Ts.name(t));
        String title = Ts.panelTitle(t);
        if (!title.isEmpty()) {
            o.addProperty("title", title);
        }
        o.add("x", axis(c, v.getXParameterName(), v.getXOutputChannel()));
        o.add("y", axis(c, v.getYParameterName(), v.getYOutputChannel()));
        G.aM z = Ts.setting(c, v.getZParameterName());
        JsonObject zo = new JsonObject();
        zo.addProperty("setting", Ts.name(z));
        String units = Ts.units(z);
        if (!units.isEmpty()) {
            zo.addProperty("units", units);
        }
        zo.add("min", Json.num(Ts.min(z), Ts.digits(z)));
        zo.add("max", Json.num(Ts.max(z), Ts.digits(z)));
        o.add("values", zo);
        double[][] cells = Ts.arrayValue(c, z);
        double[][] yBins = Ts.arrayValue(c, Ts.setting(c, v.getYParameterName()));
        int yDigits = Ts.digits(Ts.setting(c, v.getYParameterName()));
        JsonArray rows = new JsonArray();
        for (int i = 0; i < cells.length; i++) {
            JsonObject row = new JsonObject();
            row.addProperty("row", i);
            double y = yBins.length > i ? yBins[i][0] : (yBins.length == 1 && yBins[0].length > i ? yBins[0][i] : Double.NaN);
            row.add("y", Json.num(y, yDigits));
            row.add("cells", Json.row(cells[i], Ts.digits(z)));
            rows.add(row);
        }
        o.add("rows", rows);
        if (Ts.online(c)) {
            List<String> live = new ArrayList<>();
            if (v.getXOutputChannel() != null && Ts.channel(c, v.getXOutputChannel()) != null) {
                live.add(v.getXOutputChannel());
            }
            if (v.getYOutputChannel() != null && Ts.channel(c, v.getYOutputChannel()) != null) {
                live.add(v.getYOutputChannel());
            }
            if (!live.isEmpty()) {
                o.add("operating_point", readNow(c, live));
            }
        }
        return o;
    }

    private static JsonObject listCurves() throws Exception {
        G.R c = Ts.cfg();
        JsonArray out = new JsonArray();
        for (G.bm curve : Ts.curves(c)) {
            UiCurve v = Ts.curveView(curve);
            JsonObject o = new JsonObject();
            o.addProperty("name", Ts.name(curve));
            String title = Ts.panelTitle(curve);
            if (!title.isEmpty()) {
                o.addProperty("title", title);
            }
            JsonArray xs = new JsonArray();
            for (int i = 0; i < v.getXAxisParameterCount(); i++) {
                xs.add(v.getXAxisParameterName(i));
            }
            JsonArray ys = new JsonArray();
            for (int i = 0; i < v.getYAxisParameterCount(); i++) {
                ys.add(v.getYAxisParameterName(i));
            }
            o.add("x_settings", xs);
            o.add("y_settings", ys);
            out.add(o);
        }
        JsonObject o = new JsonObject();
        o.add("curves", out);
        return o;
    }

    private static JsonObject getCurve(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        String name = Args.strReq(a, "name");
        G.bv p = Ts.panel(c, name);
        if (!(p instanceof G.bm)) {
            throw new ToolError("'" + name + "' is a " + Ts.panelKind(p) + ", not a curve. Use list_curves.");
        }
        UiCurve v = Ts.curveView((G.bm) p);
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        String title = Ts.panelTitle(p);
        if (!title.isEmpty()) {
            o.addProperty("title", title);
        }
        JsonArray xs = new JsonArray();
        for (int i = 0; i < v.getXAxisParameterCount(); i++) {
            xs.add(axis(c, v.getXAxisParameterName(i), i == 0 ? v.getXAxisOutputChannelName() : null));
        }
        JsonArray ys = new JsonArray();
        for (int i = 0; i < v.getYAxisParameterCount(); i++) {
            ys.add(axis(c, v.getYAxisParameterName(i), i == 0 ? v.getYAxisOutputChannelName() : null));
        }
        o.add("x", xs);
        o.add("y", ys);
        return o;
    }

    private static JsonObject listChannels(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        String q = Args.str(a, "query", "").toLowerCase(Locale.ROOT);
        boolean activeOnly = Args.bool(a, "active_only", false);
        Set<String> active = new HashSet<>(Ts.activeChannels(c));
        JsonArray out = new JsonArray();
        for (G.aH h : Ts.channels(c)) {
            String name = Ts.name(h);
            boolean isActive = active.contains(name);
            if (activeOnly && !isActive) {
                continue;
            }
            if (!q.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            JsonObject o = Ts.describeChannel(h);
            o.remove("formula");
            if (isActive) {
                o.addProperty("active", true);
            }
            out.add(o);
        }
        JsonObject o = new JsonObject();
        o.addProperty("online", Ts.online(c));
        o.addProperty("count", out.size());
        o.add("channels", out);
        return o;
    }

    static JsonObject readNow(G.R c, List<String> names) throws Exception {
        long before = System.currentTimeMillis();
        List<String> added = Bridge.hub.ensure(c, names);
        if (!added.isEmpty() && Ts.online(c)) {
            Bridge.hub.awaitFresh(added, before, 1500);
        }
        JsonObject values = new JsonObject();
        for (String name : names) {
            G.aH h = Ts.channel(c, name);
            ChannelHub.Reading r0 = Bridge.hub.read(c, name);
            values.add(name, Json.num(r0.value, h == null ? 3 : Ts.channelDigits(h)));
        }
        return values;
    }

    private static JsonObject readChannels(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        List<String> names = Args.strList(a, "names");
        JsonObject o = new JsonObject();
        boolean online = Ts.online(c);
        o.addProperty("online", online);
        if (!online) {
            o.addProperty("note", "The ECU is offline, so these are the last values TunerStudio saw, not live data.");
        }
        if (names.isEmpty()) {
            JsonObject values = new JsonObject();
            List<String> active = Ts.activeChannels(c);
            java.util.Collections.sort(active);
            for (String name : active) {
                G.aH h = Ts.channel(c, name);
                if (h != null) {
                    values.add(name, Json.num(Ts.lastValue(h), Ts.channelDigits(h)));
                }
            }
            o.add("values", values);
            return o;
        }
        o.add("values", readNow(c, names));
        JsonObject units = new JsonObject();
        for (String name : names) {
            G.aH h = Ts.channel(c, name);
            if (h != null && !Ts.channelUnits(h).isEmpty()) {
                units.addProperty(name, Ts.channelUnits(h));
            }
        }
        o.add("units", units);
        return o;
    }

    private static JsonObject sampleChannels(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        List<String> names = Args.strList(a, "names");
        if (names.isEmpty()) {
            throw new ToolError("Give at least one channel name in 'names'.");
        }
        double duration = Math.max(0.1, Math.min(Args.num(a, "duration_s", 3), 60));
        int interval = Math.max(20, Args.integer(a, "interval_ms", 100));
        boolean series = Args.bool(a, "include_series", false);
        long before = System.currentTimeMillis();
        List<String> added = Bridge.hub.ensure(c, names);
        if (!added.isEmpty() && Ts.online(c)) {
            Bridge.hub.awaitFresh(added, before, 1500);
        }
        Map<String, List<Double>> data = new LinkedHashMap<>();
        for (String name : names) {
            data.put(name, new ArrayList<>());
        }
        List<Double> times = new ArrayList<>();
        long start = System.currentTimeMillis();
        long end = start + (long) (duration * 1000);
        while (true) {
            long now = System.currentTimeMillis();
            times.add((now - start) / 1000.0);
            for (String name : names) {
                data.get(name).add(Bridge.hub.read(c, name).value);
            }
            if (now + interval > end) {
                break;
            }
            Thread.sleep(interval);
        }
        JsonObject o = new JsonObject();
        boolean online = Ts.online(c);
        o.addProperty("online", online);
        if (!online) {
            o.addProperty("note", "The ECU is offline, so the values did not change during the sample.");
        }
        o.addProperty("samples", times.size());
        o.addProperty("duration_s", (System.currentTimeMillis() - start) / 1000.0);
        JsonObject stats = new JsonObject();
        for (String name : names) {
            G.aH h = Ts.channel(c, name);
            int digits = h == null ? 3 : Ts.channelDigits(h);
            List<Double> vals = data.get(name);
            double min = Double.POSITIVE_INFINITY;
            double max = Double.NEGATIVE_INFINITY;
            double sum = 0;
            int n0 = 0;
            for (double v : vals) {
                if (Double.isNaN(v)) {
                    continue;
                }
                min = Math.min(min, v);
                max = Math.max(max, v);
                sum += v;
                n0++;
            }
            JsonObject st = new JsonObject();
            if (n0 > 0) {
                st.add("min", Json.num(min, digits));
                st.add("max", Json.num(max, digits));
                st.add("mean", Json.num(sum / n0, digits + 1));
                st.add("last", Json.num(vals.get(vals.size() - 1), digits));
            }
            if (h != null && !Ts.channelUnits(h).isEmpty()) {
                st.addProperty("units", Ts.channelUnits(h));
            }
            if (series) {
                JsonArray arr = new JsonArray();
                for (double v : vals) {
                    arr.add(Json.num(v, digits));
                }
                st.add("series", arr);
            }
            stats.add(name, st);
        }
        o.add("channels", stats);
        if (series) {
            JsonArray t = new JsonArray();
            for (double x : times) {
                t.add(Json.num(x, 2));
            }
            o.add("time_s", t);
        }
        return o;
    }

    static JsonElement brief(G.R c, String name) {
        G.aM m = Ts.settingOrNull(c, name);
        return m == null ? com.google.gson.JsonNull.INSTANCE : Ts.value(c, m);
    }
}
