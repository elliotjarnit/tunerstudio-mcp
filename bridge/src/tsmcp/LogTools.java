package tsmcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

final class LogTools {
    private LogTools() {
    }

    static void register(McpServer s) {
        s.add(new Tool("start_datalog", Tool.Kind.ACTION,
                "Start a TunerStudio datalog of the live channels. With no path TunerStudio names the file by date and "
                        + "time in the project's log folder. The ECU must be online for data to be recorded.")
                .str("name", "Optional file name (no folder); '.mlg' is added if missing.")
                .handler(a -> {
                    if (Ts.logging()) {
                        throw new ToolError("A datalog is already running: " + Ts.logFile());
                    }
                    String name = Args.str(a, "name", null);
                    String path = null;
                    if (name != null && !name.isEmpty()) {
                        if (name.contains("/") || name.contains("\\") || name.startsWith(".")) {
                            throw new ToolError("'name' must be a plain file name; logs are saved in the project's log folder.");
                        }
                        if (!name.toLowerCase(Locale.ROOT).endsWith(".mlg")) {
                            name = name + ".mlg";
                        }
                        path = new File(Ts.datalogDir(), name).getAbsolutePath();
                    }
                    Ts.startLog(path);
                    long deadline = System.currentTimeMillis() + 3000;
                    while (!Ts.logging() && System.currentTimeMillis() < deadline) {
                        Thread.sleep(50);
                    }
                    JsonObject o = new JsonObject();
                    o.addProperty("logging", Ts.logging());
                    o.addProperty("file", Ts.logFile());
                    o.addProperty("online", Ts.online(Ts.cfg()));
                    if (!Ts.online(Ts.cfg())) {
                        o.addProperty("note", "The ECU is offline, so no records will be written until it connects.");
                    }
                    return o;
                }));

        s.add(new Tool("stop_datalog", Tool.Kind.ACTION, "Stop the running datalog and return its file path.")
                .handler(a -> {
                    String file = Ts.logFile();
                    boolean was = Ts.logging();
                    if (was) {
                        Ts.stopLog();
                    }
                    JsonObject o = new JsonObject();
                    o.addProperty("was_logging", was);
                    if (was) {
                        o.addProperty("file", file);
                    }
                    return o;
                }));

        s.add(new Tool("mark_datalog", Tool.Kind.ACTION,
                "Put a marker in the running datalog, e.g. before and after a change, so it can be found later.")
                .str("comment", "Short text stored with the marker.")
                .handler(a -> {
                    if (!Ts.logging()) {
                        throw new ToolError("No datalog is running.");
                    }
                    Ts.markLog(Args.str(a, "comment", ""));
                    JsonObject o = new JsonObject();
                    o.addProperty("marked", true);
                    return o;
                }));

        s.add(new Tool("list_datalogs", Tool.Kind.READ, "Datalog files in the project's log folder, newest first.")
                .integer("limit", "Maximum files (default 30).")
                .handler(a -> {
                    File dir = Ts.datalogDir();
                    File[] files = dir.listFiles((d0, n0) -> {
                        String l = n0.toLowerCase(Locale.ROOT);
                        return l.endsWith(".mlg") || l.endsWith(".msl");
                    });
                    List<File> list = new ArrayList<>(Arrays.asList(files == null ? new File[0] : files));
                    list.sort(Comparator.comparingLong(File::lastModified).reversed());
                    JsonArray out = new JsonArray();
                    int limit = Math.max(1, Args.integer(a, "limit", 30));
                    for (File f : list) {
                        if (out.size() >= limit) {
                            break;
                        }
                        JsonObject o = new JsonObject();
                        o.addProperty("path", f.getAbsolutePath());
                        o.addProperty("bytes", f.length());
                        o.addProperty("modified", java.time.Instant.ofEpochMilli(f.lastModified()).toString());
                        out.add(o);
                    }
                    JsonObject o = new JsonObject();
                    o.addProperty("directory", dir.getAbsolutePath());
                    o.add("files", out);
                    return o;
                }));

        s.add(new Tool("read_datalog", Tool.Kind.READ,
                "Read a binary .mlg datalog. With no channels: the field list, duration and markers. With channels: "
                        + "min, max and mean for each over the chosen time range, plus evenly spaced rows.")
                .strReq("path", "Path from list_datalogs (or a file name in the project's log folder).")
                .strList("channels", "Log field names to read, e.g. RPM, MAP, AFR. Omit to list the fields.", false)
                .num("start_s", "Start of the time range in seconds (default: beginning).")
                .num("end_s", "End of the time range in seconds (default: end).")
                .integer("max_rows", "Maximum rows to return, spread evenly over the range (default 60, at most 2000; 0 for statistics only).")
                .handler(LogTools::readLog));
    }

    private static JsonObject readLog(JsonObject a) throws Exception {
        String path = Args.strReq(a, "path");
        File f = new File(path);
        if (!f.isAbsolute()) {
            f = new File(Ts.datalogDir(), path);
        }
        if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".mlg")) {
            throw new ToolError("Only binary .mlg logs can be read.");
        }
        if (!f.isFile()) {
            throw new ToolError("No such log file: " + f.getAbsolutePath() + ". Use list_datalogs.");
        }
        if (f.getAbsolutePath().equals(Ts.logFile()) && Ts.logging()) {
            throw new ToolError("That log is still being written. Call stop_datalog first.");
        }
        Mlg log = Mlg.open(f);
        List<String> wanted = Args.strList(a, "channels");
        double from = Args.num(a, "start_s", Double.NEGATIVE_INFINITY);
        double to = Args.num(a, "end_s", Double.POSITIVE_INFINITY);
        int maxRows = Math.max(0, Math.min(Args.integer(a, "max_rows", 60), 2000));
        int timeIdx = log.timeIndex();
        JsonObject o = new JsonObject();
        o.addProperty("file", f.getAbsolutePath());

        if (wanted.isEmpty()) {
            final double[] span = {Double.NaN, Double.NaN};
            log.scan(v -> {
                if (timeIdx >= 0) {
                    if (Double.isNaN(span[0])) {
                        span[0] = v[timeIdx];
                    }
                    span[1] = v[timeIdx];
                }
            });
            o.addProperty("records", log.records);
            o.add("start_s", Json.num(span[0], 2));
            o.add("end_s", Json.num(span[1], 2));
            JsonArray fields = new JsonArray();
            for (Mlg.Field field : log.fields) {
                if (field.name.isEmpty()) {
                    continue;
                }
                fields.add(field.units.isEmpty() ? field.name : field.name + " [" + field.units + "]");
            }
            o.add("fields", fields);
            addMarkers(o, log);
            return o;
        }

        int[] idx = new int[wanted.size()];
        for (int i = 0; i < idx.length; i++) {
            idx[i] = log.indexOf(wanted.get(i));
            if (idx[i] < 0) {
                throw new ToolError("The log has no field named '" + wanted.get(i) + "'. Call read_datalog without channels to list them.");
            }
        }
        final int[] inRange = {0};
        log.scan(v -> {
            double t = timeIdx >= 0 ? v[timeIdx] : inRange[0];
            if (t >= from && t <= to) {
                inRange[0]++;
            }
        });
        int total = inRange[0];
        int stride = maxRows == 0 ? Integer.MAX_VALUE : Math.max(1, (int) Math.ceil(total / (double) maxRows));
        double[] min = new double[idx.length];
        double[] max = new double[idx.length];
        double[] sum = new double[idx.length];
        Arrays.fill(min, Double.POSITIVE_INFINITY);
        Arrays.fill(max, Double.NEGATIVE_INFINITY);
        JsonArray rows = new JsonArray();
        final int[] seen = {0};
        log.scan(v -> {
            double t = timeIdx >= 0 ? v[timeIdx] : seen[0];
            if (t < from || t > to) {
                return;
            }
            for (int i = 0; i < idx.length; i++) {
                double x = v[idx[i]];
                min[i] = Math.min(min[i], x);
                max[i] = Math.max(max[i], x);
                sum[i] += x;
            }
            if (seen[0] % stride == 0 && rows.size() < maxRows) {
                JsonArray row = new JsonArray();
                row.add(Json.num(t, 2));
                for (int i = 0; i < idx.length; i++) {
                    row.add(Json.num(v[idx[i]], Math.max(1, log.fields.get(idx[i]).digits) + 1));
                }
                rows.add(row);
            }
            seen[0]++;
        });
        o.addProperty("records_in_range", total);
        JsonObject stats = new JsonObject();
        for (int i = 0; i < idx.length; i++) {
            Mlg.Field field = log.fields.get(idx[i]);
            JsonObject st = new JsonObject();
            if (total > 0) {
                int d = Math.max(1, field.digits) + 1;
                st.add("min", Json.num(min[i], d));
                st.add("max", Json.num(max[i], d));
                st.add("mean", Json.num(sum[i] / total, d));
            }
            if (!field.units.isEmpty()) {
                st.addProperty("units", field.units);
            }
            stats.add(field.name, st);
        }
        o.add("statistics", stats);
        if (maxRows > 0) {
            JsonArray cols = new JsonArray();
            cols.add("time_s");
            for (int i : idx) {
                cols.add(log.fields.get(i).name);
            }
            o.add("columns", cols);
            o.add("rows", rows);
        }
        addMarkers(o, log);
        if (log.badChecksums > 0) {
            o.addProperty("records_skipped_bad_checksum", log.badChecksums);
        }
        return o;
    }

    private static void addMarkers(JsonObject o, Mlg log) {
        if (log.markers.isEmpty()) {
            return;
        }
        JsonArray out = new JsonArray();
        for (Mlg.Marker m : log.markers) {
            JsonObject mo = new JsonObject();
            mo.add("time_s", Json.num(m.time, 2));
            mo.addProperty("text", m.text);
            out.add(mo);
        }
        o.add("markers", out);
    }
}
