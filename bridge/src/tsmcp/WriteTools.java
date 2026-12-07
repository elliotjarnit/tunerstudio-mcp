package tsmcp;

import com.efiAnalytics.plugin.ecu.UiTable;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

final class WriteTools {
    private static String restorePointFor;

    private WriteTools() {
    }

    static void register(McpServer s) {
        s.add(new Tool("set_setting", Tool.Kind.WRITE,
                "Change one setting. While the ECU is online the new value reaches the controller's RAM within a "
                        + "fraction of a second and affects the running engine; call burn to make it permanent. "
                        + "TunerStudio validates the value against the setting's limits and rejects it if out of range.")
                .strReq("name", "Setting name from search_settings.")
                .any("value", "New value: a number for scalars, the exact option text for option lists, or for arrays "
                        + "the complete array (a flat list for 1D, a list of rows for 2D).", false)
                .objList("cells", "For arrays, change only some cells: [{row, col, value}] for 2D or [{index, value}] "
                        + "for 1D, zero-based.", false)
                .bool("allow_disabled", "Write even though TunerStudio currently greys this setting out (default false).")
                .handler(WriteTools::setSetting));

        s.add(new Tool("set_table", Tool.Kind.WRITE,
                "Change cells of a 3D table. Each cell is addressed by row (Y-axis bin index) and col (X-axis bin index), "
                        + "zero-based, as shown by get_table. mode 'set' writes the value, 'add' adds it, 'multiply' scales "
                        + "the existing cell by it (e.g. 1.05 for +5%). All cells are validated before any is written.")
                .strReq("name", "Table name from list_tables.")
                .objList("cells", "[{row, col, value}] and/or regions [{row_from, row_to, col_from, col_to, value}] (inclusive).", true)
                .str("mode", "set (default), add, or multiply.")
                .handler(WriteTools::setTable));

        s.add(new Tool("burn", Tool.Kind.WRITE,
                "Make the changes currently in the controller's RAM permanent by burning them to flash. "
                        + "Until burned, changes are lost when the ECU loses power.")
                .handler(a -> {
                    G.R c = Ts.cfg();
                    if (!Ts.online(c)) {
                        throw new ToolError("The ECU is offline, so there is nothing to burn. Offline edits stay in the tune.");
                    }
                    Ts.burn(c);
                    JsonObject o = new JsonObject();
                    o.addProperty("burned", true);
                    o.addProperty("unburned_changes", Ts.unburned(c));
                    Bridge.audit.record("burn", o);
                    return o;
                }));

        s.add(new Tool("undo", Tool.Kind.WRITE,
                "Undo the most recent edit to the tune (TunerStudio's own undo stack). While online the reverted value is sent to the controller.")
                .handler(a -> undoRedo(true)));
        s.add(new Tool("redo", Tool.Kind.WRITE, "Redo the edit most recently undone.")
                .handler(a -> undoRedo(false)));

        s.add(new Tool("send_controller_command", Tool.Kind.WRITE,
                "Send a named firmware command (test modes, injector or coil tests, idle valve tests, resets). "
                        + "These can fire injectors and coils or move actuators: only use one the user asked for.")
                .strReq("name", "Command name from list_controller_commands or a dialog's command button.")
                .bool("confirm", "Must be true: confirms the user asked for this command.")
                .handler(WriteTools::sendCommand));

        s.add(new Tool("go_online", Tool.Kind.ACTION, "Ask TunerStudio to connect to the ECU.")
                .handler(a -> connection(true)));
        s.add(new Tool("go_offline", Tool.Kind.ACTION,
                "Ask TunerStudio to disconnect from the ECU. Edits made offline are kept in the tune.")
                .handler(a -> connection(false)));

        s.add(new Tool("open_project", Tool.Kind.ACTION,
                "Open a TunerStudio project folder when no project is open. TunerStudio then connects to that "
                        + "project's ECU on its own if it is reachable.")
                .strReq("path", "Project folder (it contains projectCfg/project.properties).")
                .handler(a -> {
                    if (Ts.projectOpen()) {
                        throw new ToolError("A project is already open. Close it in TunerStudio first; the bridge does not switch projects on its own.");
                    }
                    File dir = new File(Args.strReq(a, "path"));
                    if (!new File(dir, "projectCfg" + File.separator + "project.properties").isFile()) {
                        throw new ToolError(dir + " is not a TunerStudio project folder.");
                    }
                    Ts.openProject(dir);
                    long deadline = System.currentTimeMillis() + 20000;
                    while (!Ts.projectOpen() && System.currentTimeMillis() < deadline) {
                        Thread.sleep(200);
                    }
                    if (!Ts.projectOpen()) {
                        throw new ToolError("TunerStudio has not finished opening the project. Check its window for a prompt.");
                    }
                    return ReadTools.status();
                }));

        s.add(new Tool("save_tune", Tool.Kind.ACTION,
                "Save the current tune to an .msq file. With no path, saves the project's CurrentTune.msq.")
                .str("path", "File name or path ending in .msq; a bare name is saved in the project folder.")
                .bool("overwrite", "Replace the file if it exists (default false).")
                .handler(WriteTools::saveTune));

        s.add(new Tool("create_restore_point", Tool.Kind.ACTION,
                "Save a TunerStudio restore point of the current tune, for rolling back later.")
                .str("note", "Short note stored with the restore point.")
                .handler(a -> {
                    G.R c = Ts.cfg();
                    File f = Ts.createRestorePoint(c, Args.str(a, "note", "MCP restore point"));
                    if (f == null) {
                        throw new ToolError("TunerStudio could not create a restore point (no project open, or this edition does not support them). Use save_tune instead.");
                    }
                    JsonObject o = new JsonObject();
                    o.addProperty("file", f.getAbsolutePath());
                    return o;
                }));

        s.add(new Tool("list_tune_files", Tool.Kind.READ,
                "Tune files (.msq) in the project folder and its restore points, newest first.")
                .handler(a -> listTunes()));

        s.add(new Tool("compare_tune", Tool.Kind.READ,
                "Compare the current tune with an .msq file and list the settings that differ.")
                .strReq("path", "Path from list_tune_files.")
                .integer("limit", "Maximum settings to list (default 100).")
                .handler(a -> {
                    G.R c = Ts.cfg();
                    File f = tuneFile(Args.strReq(a, "path"), true);
                    JsonArray diffs = Ts.compareWithFile(c, f, Math.max(1, Args.integer(a, "limit", 100)));
                    JsonObject o = new JsonObject();
                    o.addProperty("file", f.getAbsolutePath());
                    o.addProperty("differences", diffs.size());
                    o.add("settings", diffs);
                    return o;
                }));

        s.add(new Tool("load_tune", Tool.Kind.WRITE,
                "Load an .msq file (or restore point) over the current tune. While online, every changed setting is "
                        + "written to the controller and burned. This replaces the whole tune: only do it when the user asked.")
                .strReq("path", "Path from list_tune_files.")
                .bool("confirm", "Must be true: confirms the user asked to load this tune.")
                .handler(WriteTools::loadTune));

        s.add(new Tool("get_change_log", Tool.Kind.READ,
                "Recent changes made through this bridge (settings written, burns, commands, tune loads), oldest first.")
                .integer("limit", "How many entries (default 50).")
                .handler(a -> {
                    JsonArray out = new JsonArray();
                    for (String line : Bridge.audit.tail(Math.max(1, Math.min(Args.integer(a, "limit", 50), 1000)))) {
                        try {
                            out.add(com.google.gson.JsonParser.parseString(line));
                        } catch (Exception e) {
                            out.add(line);
                        }
                    }
                    JsonObject o = new JsonObject();
                    o.addProperty("file", Bridge.audit.file().getAbsolutePath());
                    o.add("entries", out);
                    return o;
                }));

        s.add(new Tool("send_raw_command", Tool.Kind.WRITE,
                "Send raw payload bytes to the controller (TunerStudio adds the serial envelope and CRC) and return the "
                        + "reply. Disabled unless allowRawCommands=true in the bridge settings.")
                .strReq("hex", "Payload bytes as hex, e.g. '63' for the 'c' comms test.")
                .integer("reply_length", "Expected reply payload length in bytes (default 0).")
                .handler(WriteTools::rawCommand));
    }

    private static synchronized String ensureRestorePoint(G.R c) {
        if (!Bridge.config.autoRestorePoint) {
            return null;
        }
        String key = Ts.configName(c) + "@" + System.identityHashCode(c);
        if (key.equals(restorePointFor)) {
            return null;
        }
        restorePointFor = key;
        try {
            File f = Ts.createRestorePoint(c, "Before MCP changes");
            return f == null ? null : f.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    private static long lastEdit;

    // TunerStudio merges edits within ~20 ms into one undo step; spacing keeps one tool call per step.
    private static synchronized void pace() throws InterruptedException {
        long wait = lastEdit + 60 - System.currentTimeMillis();
        if (wait > 0) {
            Thread.sleep(wait);
        }
        lastEdit = System.currentTimeMillis();
    }

    private static synchronized void edited() {
        lastEdit = System.currentTimeMillis();
    }

    private static void addState(G.R c, JsonObject o, int changed) {
        boolean online = Ts.online(c);
        o.addProperty("online", online);
        if (changed > 0) {
            o.addProperty("note", online
                    ? "Sent to the controller's RAM. Not permanent until burn is called."
                    : "ECU is offline: the change is in the tune only. When TunerStudio reconnects it compares the tune "
                            + "with the controller and asks the user which to keep.");
        } else {
            o.addProperty("note", "The value was already set; nothing changed.");
        }
    }

    private static JsonObject setSetting(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        String name = Args.strReq(a, "name");
        G.aM m = Ts.setting(c, name);
        JsonElement value = Args.has(a, "value") ? a.get("value") : null;
        JsonArray cells = Args.arr(a, "cells");
        if (value == null && cells == null) {
            throw new ToolError("Give 'value' or 'cells'.");
        }
        if (!Args.bool(a, "allow_disabled", false) && !Ts.enabled(c, name)) {
            throw new ToolError("TunerStudio currently disables '" + name + "' because of other settings, so changing it "
                    + "would normally have no effect. Pass allow_disabled=true to write it anyway.");
        }
        String restore = ensureRestorePoint(c);
        pace();
        Ts.WriteResult res = Ts.edt(() -> Ts.write(c, m, value, cells));
        edited();
        JsonObject o = res.json;
        String units = Ts.units(m);
        if (!units.isEmpty()) {
            o.addProperty("units", units);
        }
        if (Ts.needsPowerCycle(m) && res.changed > 0) {
            o.addProperty("requires_power_cycle", true);
        }
        if (restore != null) {
            o.addProperty("restore_point_saved", restore);
        }
        addState(c, o, res.changed);
        if (res.changed > 0) {
            Bridge.audit.record("set_setting", o);
        }
        return o;
    }

    private static JsonObject setTable(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        G.be table = Ts.table(c, Args.strReq(a, "name"));
        UiTable view = Ts.tableView(table);
        G.aM z = Ts.setting(c, view.getZParameterName());
        JsonArray in = Args.arr(a, "cells");
        if (in == null || in.size() == 0) {
            throw new ToolError("Give at least one entry in 'cells'.");
        }
        String mode = Args.str(a, "mode", "set");
        if (!Arrays.asList("set", "add", "multiply").contains(mode)) {
            throw new ToolError("mode must be set, add or multiply.");
        }
        int rows = Ts.rows(z);
        int cols = Ts.cols(z);
        double[][] current = Ts.arrayValue(c, z);
        JsonArray cells = new JsonArray();
        boolean[][] seen = new boolean[rows][cols];
        for (JsonElement e : in) {
            JsonObject spec = e.getAsJsonObject();
            if (!spec.has("value")) {
                throw new ToolError("Each entry in 'cells' needs a 'value'.");
            }
            double v = spec.get("value").getAsDouble();
            int r0;
            int r1;
            int c0;
            int c1;
            if (spec.has("row") || spec.has("col")) {
                if (!spec.has("row") || !spec.has("col")) {
                    throw new ToolError("A cell needs both 'row' and 'col'.");
                }
                r0 = spec.get("row").getAsInt();
                r1 = r0;
                c0 = spec.get("col").getAsInt();
                c1 = c0;
            } else {
                r0 = spec.has("row_from") ? spec.get("row_from").getAsInt() : 0;
                r1 = spec.has("row_to") ? spec.get("row_to").getAsInt() : rows - 1;
                c0 = spec.has("col_from") ? spec.get("col_from").getAsInt() : 0;
                c1 = spec.has("col_to") ? spec.get("col_to").getAsInt() : cols - 1;
            }
            if (r0 < 0 || c0 < 0 || r1 >= rows || c1 >= cols || r0 > r1 || c0 > c1) {
                throw new ToolError("Cell range rows " + r0 + "-" + r1 + ", cols " + c0 + "-" + c1 + " is outside the "
                        + rows + "x" + cols + " table (zero-based).");
            }
            for (int i = r0; i <= r1; i++) {
                for (int j = c0; j <= c1; j++) {
                    if (seen[i][j]) {
                        throw new ToolError("Cell [" + i + "][" + j + "] is listed more than once.");
                    }
                    seen[i][j] = true;
                    double nv = "set".equals(mode) ? v : "add".equals(mode) ? current[i][j] + v : current[i][j] * v;
                    JsonObject cell = new JsonObject();
                    cell.addProperty("row", i);
                    cell.addProperty("col", j);
                    cell.addProperty("value", nv);
                    cells.add(cell);
                }
            }
        }
        String restore = ensureRestorePoint(c);
        pace();
        Ts.WriteResult res = Ts.edt(() -> Ts.write(c, z, null, cells));
        edited();
        JsonObject o = res.json;
        o.addProperty("table", Ts.name(table));
        o.addProperty("mode", mode);
        if (restore != null) {
            o.addProperty("restore_point_saved", restore);
        }
        addState(c, o, res.changed);
        if (res.changed > 0) {
            Bridge.audit.record("set_table", o);
        }
        return o;
    }

    private static JsonObject undoRedo(boolean undo) throws Exception {
        G.R c = Ts.cfg();
        pace();
        List<String> names = Ts.edt(() -> Ts.undoRedo(c, undo));
        JsonObject o = new JsonObject();
        o.add(undo ? "reverted_settings" : "reapplied_settings", Json.strings(names));
        if (names.isEmpty()) {
            o.addProperty("note", undo ? "Nothing to undo." : "Nothing to redo.");
        } else {
            JsonObject now = new JsonObject();
            for (String name : names) {
                G.aM m = Ts.settingOrNull(c, name);
                if (m != null && !"array".equals(Ts.settingClass(m))) {
                    now.add(name, Ts.value(c, m));
                }
            }
            o.add("values_now", now);
            o.addProperty("online", Ts.online(c));
            Bridge.audit.record(undo ? "undo" : "redo", o);
        }
        return o;
    }

    private static JsonObject sendCommand(JsonObject a) throws Exception {
        if (!Bridge.config.allowControllerCommands) {
            throw new ToolError("Controller commands are disabled (allowControllerCommands=false in the bridge settings).");
        }
        G.R c = Ts.cfg();
        String name = Args.strReq(a, "name");
        if (!Args.bool(a, "confirm", false)) {
            throw new ToolError("Controller commands can fire injectors and coils or move actuators. Pass confirm=true only when the user asked for '" + name + "'.");
        }
        if (!Ts.controllerCommands(c).containsKey(name)) {
            throw new ToolError("No controller command named '" + name + "'. Use list_controller_commands.");
        }
        if (!Ts.online(c)) {
            throw new ToolError("The ECU is offline; the command was not sent.");
        }
        Ts.sendControllerCommand(c, name);
        JsonObject o = new JsonObject();
        o.addProperty("sent", name);
        Bridge.audit.record("send_controller_command", o);
        return o;
    }

    private static JsonObject connection(boolean online) throws Exception {
        G.R c = Ts.cfg();
        if (online) {
            Ts.goOnline(c);
            long deadline = System.currentTimeMillis() + 8000;
            while (!Ts.online(c) && System.currentTimeMillis() < deadline) {
                Thread.sleep(100);
            }
        } else {
            Ts.goOffline(c);
            Thread.sleep(300);
        }
        JsonObject o = new JsonObject();
        o.addProperty("online", Ts.online(c));
        if (online && !Ts.online(c)) {
            o.addProperty("note", "TunerStudio is trying to connect but the ECU has not answered yet. Check get_status again shortly.");
        }
        return o;
    }

    private static File tuneFile(String path, boolean mustExist) throws ToolError {
        File f = new File(path);
        if (!f.isAbsolute()) {
            f = new File(Ts.projectDir(), path);
        }
        if (!f.getName().toLowerCase().endsWith(".msq")) {
            throw new ToolError("Tune files must end in .msq.");
        }
        if (mustExist && !f.isFile()) {
            throw new ToolError("No such tune file: " + f.getAbsolutePath() + ". Use list_tune_files.");
        }
        return f;
    }

    private static JsonObject saveTune(JsonObject a) throws Exception {
        G.R c = Ts.cfg();
        JsonObject o = new JsonObject();
        String path = Args.str(a, "path", null);
        if (path == null || path.isEmpty()) {
            File f = Ts.saveCurrentTune(c);
            if (f == null) {
                throw new ToolError("TunerStudio did not save the current tune (is a project open?).");
            }
            o.addProperty("file", f.getAbsolutePath());
            return o;
        }
        File f = tuneFile(path, false);
        if (f.exists() && !Args.bool(a, "overwrite", false)) {
            throw new ToolError(f.getAbsolutePath() + " already exists. Pass overwrite=true to replace it, or choose another name.");
        }
        if (f.getParentFile() == null || !f.getParentFile().isDirectory()) {
            throw new ToolError("Folder does not exist: " + f.getParent());
        }
        Ts.saveTuneCopy(c, f);
        o.addProperty("file", f.getAbsolutePath());
        return o;
    }

    private static void addTunes(JsonArray out, File dir, String kind) {
        File[] files = dir == null ? null : dir.listFiles((d0, n0) -> n0.toLowerCase().endsWith(".msq"));
        if (files == null) {
            return;
        }
        List<File> list = new ArrayList<>(Arrays.asList(files));
        list.sort(Comparator.comparingLong(File::lastModified).reversed());
        for (File f : list) {
            JsonObject o = new JsonObject();
            o.addProperty("path", f.getAbsolutePath());
            o.addProperty("kind", kind);
            o.addProperty("modified", java.time.Instant.ofEpochMilli(f.lastModified()).toString());
            out.add(o);
        }
    }

    private static JsonObject listTunes() throws Exception {
        JsonArray out = new JsonArray();
        addTunes(out, Ts.projectDir(), "tune");
        try {
            addTunes(out, Ts.restorePointDir(), "restore_point");
        } catch (Exception e) {
        }
        JsonObject o = new JsonObject();
        o.add("files", out);
        return o;
    }

    private static JsonObject loadTune(JsonObject a) throws Exception {
        if (!Bridge.config.allowTuneLoad) {
            throw new ToolError("Loading tunes is disabled (allowTuneLoad=false in the bridge settings).");
        }
        G.R c = Ts.cfg();
        File f = tuneFile(Args.strReq(a, "path"), true);
        if (!Args.bool(a, "confirm", false)) {
            throw new ToolError("Loading a tune replaces every setting and, while online, writes and burns them to the controller. "
                    + "Pass confirm=true only when the user asked to load " + f.getName() + ". compare_tune shows what would change.");
        }
        String restore = ensureRestorePoint(c);
        int before = Ts.compareWithFile(c, f, 100000).size();
        pace();
        Ts.loadTune(c, f);
        edited();
        boolean online = Ts.online(c);
        if (online) {
            Ts.burn(c);
        }
        JsonObject o = new JsonObject();
        o.addProperty("loaded", f.getAbsolutePath());
        o.addProperty("settings_changed", before);
        o.addProperty("online", online);
        o.addProperty("burned", online);
        if (restore != null) {
            o.addProperty("restore_point_saved", restore);
        }
        Bridge.audit.record("load_tune", o);
        return o;
    }

    private static JsonObject rawCommand(JsonObject a) throws Exception {
        if (!Bridge.config.allowRawCommands) {
            throw new ToolError("Raw commands are disabled. Set allowRawCommands=true in " + Bridge.config.dir
                    + "/config.properties and restart TunerStudio to enable them.");
        }
        G.R c = Ts.cfg();
        if (!Ts.online(c)) {
            throw new ToolError("The ECU is offline; nothing was sent.");
        }
        String hex = Args.strReq(a, "hex").replaceAll("[\\s:,]|0x", "");
        if (hex.isEmpty() || hex.length() % 2 != 0 || !hex.matches("[0-9a-fA-F]+")) {
            throw new ToolError("'hex' must be an even number of hex digits.");
        }
        int[] payload = new int[hex.length() / 2];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        }
        int[] reply = Ts.rawCommand(c, payload, Math.max(0, Args.integer(a, "reply_length", 0)), 2000);
        StringBuilder sb = new StringBuilder();
        for (int b : reply) {
            sb.append(String.format("%02x", b & 0xff));
        }
        JsonObject o = new JsonObject();
        o.addProperty("sent", hex.toLowerCase());
        o.addProperty("reply", sb.toString());
        Bridge.audit.record("send_raw_command", o);
        return o;
    }
}
