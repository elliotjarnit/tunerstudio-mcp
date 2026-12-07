package tsmcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

// Every obfuscated name here is from TunerStudio MS 3.3.01; see docs/INTERNALS.md.
// Don't name a local variable after a TunerStudio package (G, W, V, d, n, r, ...): it shadows the package.
public final class Ts {
    public static final String SUPPORTED_VERSION = "3.3.01";

    private Ts() {
    }

    public static String version() {
        return r.a.a;
    }

    public static String product() {
        return r.a.b + " " + r.a.c;
    }

    public static boolean feature(String flag) {
        return r.i.a().a(flag);
    }

    public static final String FEATURE_DATALOG = ";'rew-043;lh/lhoi";
    public static final String FEATURE_RESTORE_POINTS = "-=fds[pfds[pgd-0";
    public static final String FEATURE_ACTIONS = "09BDPO;L,;l;ldpo;l5 ";

    public static G.R cfg() throws ToolError {
        G.R c = G.T.a().c();
        if (c == null) {
            throw new ToolError("No project is open in TunerStudio, so there is no ECU configuration to work with.");
        }
        return c;
    }

    public static String[] configNames() {
        String[] names = G.T.a().d();
        return names == null ? new String[0] : names;
    }

    public static <T> T edt(Callable<T> work) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return work.call();
        }
        final Object[] out = new Object[1];
        final Throwable[] err = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                out[0] = work.call();
            } catch (Throwable t) {
                err[0] = t;
            }
        });
        if (err[0] instanceof Exception) {
            throw (Exception) err[0];
        }
        if (err[0] != null) {
            throw new RuntimeException(err[0]);
        }
        @SuppressWarnings("unchecked")
        T result = (T) out[0];
        return result;
    }

    public static JsonObject projectInfo() {
        JsonObject o = new JsonObject();
        aE.a p = aE.a.A();
        if (p == null) {
            return o;
        }
        o.addProperty("name", p.u());
        o.addProperty("directory", new File(p.t()).getPath());
        o.addProperty("datalog_directory", new File(p.q()).getPath());
        try {
            o.addProperty("restore_point_directory", r.j.b(p).getAbsolutePath());
        } catch (Exception e) {
        }
        return o;
    }

    public static File projectDir() throws ToolError {
        aE.a p = aE.a.A();
        if (p == null) {
            throw new ToolError("No project is open in TunerStudio.");
        }
        return new File(p.t());
    }

    public static File datalogDir() throws ToolError {
        aE.a p = aE.a.A();
        if (p == null) {
            throw new ToolError("No project is open in TunerStudio.");
        }
        return new File(p.q());
    }

    public static File restorePointDir() throws ToolError {
        aE.a p = aE.a.A();
        if (p == null) {
            throw new ToolError("No project is open in TunerStudio.");
        }
        return r.j.b(p);
    }

    public static void openProject(File dir) {
        aP.f.a().a((java.awt.Window) aP.dd.a().c(), dir.getAbsolutePath());
    }

    public static boolean projectOpen() {
        return aE.a.A() != null && G.T.a().c() != null;
    }

    public static boolean online(G.R c) {
        return c.R();
    }

    public static void goOnline(G.R c) throws Exception {
        c.C().d();
    }

    public static void goOffline(G.R c) {
        c.C().c();
    }

    public static boolean writesQueued(G.R c) {
        try {
            return c.C().x();
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean unburned(G.R c) {
        try {
            return c.C().C();
        } catch (Exception e) {
            return false;
        }
    }

    public static void burn(G.R c) {
        c.I();
    }

    public static void flush(G.R c) {
        c.ah();
    }

    public static String signature(G.R c) {
        return c.i();
    }

    public static String firmware(G.R c) {
        try {
            return c.P();
        } catch (Exception e) {
            return null;
        }
    }

    public static JsonObject pageDump(G.R c) {
        JsonObject o = new JsonObject();
        G.Y img = c.p();
        for (int page = 0; page < img.e(); page++) {
            int[] bytes = img.b(page);
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (int b : bytes) {
                sb.append(String.format("%02x", b == Integer.MIN_VALUE ? 0 : b & 0xff));
            }
            o.addProperty(String.valueOf(page + 1), sb.toString());
        }
        return o;
    }

    public static String[] settingNames(G.R c) {
        return c.k();
    }

    public static G.aM setting(G.R c, String name) throws ToolError {
        G.aM m = c.c(name);
        if (m == null) {
            throw new ToolError("No setting named '" + name + "'. Use search_settings to find the right name.");
        }
        return m;
    }

    public static G.aM settingOrNull(G.R c, String name) {
        return c.c(name);
    }

    public static String name(G.Q item) {
        return item.aL();
    }

    public static String configName(G.R c) {
        return c.c();
    }

    public static String units(G.aM m) {
        String u = safeUnits(m);
        return u == null ? "" : u;
    }

    public static int digits(G.aM m) {
        return m.v();
    }

    public static double min(G.aM m) {
        return safe(() -> m.r());
    }

    public static double max(G.aM m) {
        return safe(() -> m.s());
    }

    public static int page(G.aM m) {
        return isPcVariable(m) ? 0 : m.d() + 1;
    }

    public static boolean needsPowerCycle(G.aM m) {
        return m.E();
    }

    public static String channelUnits(G.aH h) {
        String u = h.e();
        return u == null ? "" : u;
    }

    public static List<String> panelSettings(G.bv panel) {
        List<String> out = new ArrayList<>();
        collectPanelSettings(panel, out);
        return out;
    }

    private static void collectPanelSettings(G.bv panel, List<String> out) {
        Iterator<?> it = panel.F();
        while (it.hasNext()) {
            Object f = it.next();
            if (f instanceof G.bq) {
                String setting = ((G.bq) f).b();
                if (setting != null && !setting.isEmpty() && !out.contains(setting)) {
                    out.add(setting);
                }
            }
        }
        Iterator<?> kids = panel.K();
        while (kids.hasNext()) {
            collectPanelSettings((G.bv) kids.next(), out);
        }
    }

    public static String settingClass(G.aM m) {
        return m.i();
    }

    public static boolean isPcVariable(G.aM m) {
        return m.d() < 0;
    }

    public static int rows(G.aM m) {
        return m.a();
    }

    public static int cols(G.aM m) {
        return m.m();
    }

    public static String unquote(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"")) {
            t = t.substring(1, t.length() - 1);
        }
        return t;
    }

    public static JsonElement value(G.R c, G.aM m) {
        try {
            G.Y img = c.p();
            String cls = m.i();
            int digits = m.v();
            if ("bits".equals(cls)) {
                return new com.google.gson.JsonPrimitive(unquote(m.f(img)));
            }
            if ("scalar".equals(cls)) {
                return Json.num(m.j(img), digits);
            }
            if ("string".equals(cls)) {
                return new com.google.gson.JsonPrimitive(String.valueOf(m.d(img)));
            }
            double[][] v = m.i(img);
            if (m.m() == 1) {
                JsonArray flat = new JsonArray();
                for (double[] row : v) {
                    flat.add(Json.num(row[0], digits));
                }
                return flat;
            }
            if (m.a() == 1) {
                return Json.row(v[0], digits);
            }
            JsonArray rowsOut = new JsonArray();
            for (double[] row : v) {
                rowsOut.add(Json.row(row, digits));
            }
            return rowsOut;
        } catch (Exception e) {
            return com.google.gson.JsonNull.INSTANCE;
        }
    }

    public static double[][] arrayValue(G.R c, G.aM m) throws Exception {
        return m.i(c.p());
    }

    public static boolean loaded(G.R c, G.aM m) {
        try {
            return m.n(c.p());
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean enabled(G.R c, String name) {
        try {
            return G.bM.i(c, name);
        } catch (Exception e) {
            return true;
        }
    }

    public static String help(G.R c, String name) {
        try {
            return c.w(name);
        } catch (Exception e) {
            return null;
        }
    }

    public static String menuPath(G.R c, String name) {
        try {
            return G.bM.b(c, name);
        } catch (Exception e) {
            return null;
        }
    }

    public static JsonObject describeSetting(G.R c, G.aM m, boolean detail) {
        JsonObject o = new JsonObject();
        String name = m.aL();
        String cls = m.i();
        o.addProperty("name", name);
        o.addProperty("type", cls);
        UiIndex.Field f = uiIndex(c).fields.get(name);
        if (f != null && f.label != null && !f.label.isEmpty()) {
            o.addProperty("label", f.label);
        }
        String units = safeUnits(m);
        if (units != null && !units.isEmpty()) {
            o.addProperty("units", units);
        }
        if ("array".equals(cls)) {
            o.addProperty("rows", m.a());
            o.addProperty("cols", m.m());
        }
        if (!detail) {
            if (!"array".equals(cls)) {
                o.add("value", value(c, m));
            }
            return o;
        }
        o.add("value", value(c, m));
        if ("scalar".equals(cls) || "array".equals(cls)) {
            o.add("min", Json.num(safe(() -> m.r()), m.v()));
            o.add("max", Json.num(safe(() -> m.s()), m.v()));
            o.addProperty("digits", m.v());
        }
        if ("bits".equals(cls)) {
            JsonArray opts = new JsonArray();
            for (Object opt : m.y()) {
                String s = unquote(String.valueOf(opt));
                if (!s.equals("INVALID") && !s.isEmpty()) {
                    opts.add(s);
                }
            }
            o.add("options", opts);
        }
        if (f != null) {
            o.addProperty("dialog", f.dialog);
            if (f.dialogTitle != null && !f.dialogTitle.isEmpty()) {
                o.addProperty("dialog_title", f.dialogTitle);
            }
        }
        String path = menuPath(c, name);
        if (path != null) {
            o.addProperty("menu_path", path);
        }
        String h = help(c, name);
        if (h != null && !h.isEmpty()) {
            o.addProperty("help", h);
        }
        o.addProperty("enabled", enabled(c, name));
        if (isPcVariable(m)) {
            o.addProperty("pc_variable", true);
        } else {
            o.addProperty("page", m.d() + 1);
            o.addProperty("offset", m.g());
        }
        if (m.H()) {
            o.addProperty("read_only", true);
        }
        if (m.E()) {
            o.addProperty("requires_power_cycle", true);
        }
        if (!loaded(c, m)) {
            o.addProperty("loaded", false);
        }
        return o;
    }

    private static String safeUnits(G.aM m) {
        try {
            return m.p();
        } catch (Exception e) {
            return null;
        }
    }

    private interface DoubleCall {
        double get() throws Exception;
    }

    private static double safe(DoubleCall call) {
        try {
            return call.get();
        } catch (Exception e) {
            return Double.NaN;
        }
    }

    public static final class WriteResult {
        public final JsonObject json = new JsonObject();
        public int changed;
    }

    public static WriteResult write(G.R c, G.aM m, JsonElement value, JsonArray cells) throws Exception {
        WriteResult res = new WriteResult();
        G.Y img = c.p();
        String cls = m.i();
        String name = m.aL();
        res.json.addProperty("name", name);
        if (m.H()) {
            throw new ToolError("'" + name + "' is marked read-only in the ECU definition.");
        }
        try {
            if ("scalar".equals(cls)) {
                if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                    throw new ToolError("'" + name + "' is a scalar: pass a number in 'value'.");
                }
                double before = m.j(img);
                m.a(img, value.getAsDouble());
                double after = m.j(img);
                res.json.add("old", Json.num(before, m.v()));
                res.json.add("new", Json.num(after, m.v()));
                res.changed = before == after ? 0 : 1;
            } else if ("bits".equals(cls) || "string".equals(cls)) {
                if (value == null || !value.isJsonPrimitive()) {
                    throw new ToolError("'" + name + "' takes text: pass the option text in 'value'.");
                }
                boolean bits = "bits".equals(cls);
                String before = bits ? m.f(img) : m.d(img);
                String wanted = value.getAsString();
                if (bits) {
                    wanted = matchOption(m, wanted);
                }
                m.a(img, wanted);
                String after = bits ? m.f(img) : m.d(img);
                res.json.addProperty("old", bits ? unquote(before) : before);
                res.json.addProperty("new", bits ? unquote(after) : after);
                res.changed = String.valueOf(before).equals(String.valueOf(after)) ? 0 : 1;
            } else {
                writeArray(c, m, value, cells, res);
            }
        } catch (V.j range) {
            throw new ToolError("Value rejected for '" + name + "': " + range.getMessage()
                    + " (allowed " + Json.num(safe(() -> m.r()), m.v()) + " to " + Json.num(safe(() -> m.s()), m.v())
                    + " " + String.valueOf(safeUnits(m)) + "). Nothing was changed by this value.");
        } catch (V.g bad) {
            throw new ToolError("Value rejected for '" + name + "': " + bad.getMessage());
        }
        return res;
    }

    private static String matchOption(G.aM m, String wanted) throws ToolError {
        List<String> valid = new ArrayList<>();
        String loose = null;
        String bare = unquote(wanted);
        for (Object opt : m.y()) {
            String raw = String.valueOf(opt);
            String s = unquote(raw);
            if (s.equals("INVALID") || s.isEmpty()) {
                continue;
            }
            if (s.equals(bare)) {
                return raw;
            }
            if (s.equalsIgnoreCase(bare)) {
                loose = raw;
            }
            valid.add(s);
        }
        if (loose != null) {
            return loose;
        }
        throw new ToolError("'" + wanted + "' is not an option of '" + m.aL() + "'. Options: " + valid);
    }

    private static void writeArray(G.R c, G.aM m, JsonElement value, JsonArray cells, WriteResult res) throws Exception {
        G.Y img = c.p();
        int rows = m.a();
        int cols = m.m();
        double[][] before = m.i(img);
        double[][] target = new double[rows][cols];
        boolean[][] set = new boolean[rows][cols];
        String name = m.aL();
        if (value != null && !value.isJsonNull()) {
            if (!value.isJsonArray()) {
                throw new ToolError("'" + name + "' is a " + rows + "x" + cols + " array: pass an array in 'value' or use 'cells'.");
            }
            JsonArray a = value.getAsJsonArray();
            boolean nested = a.size() > 0 && a.get(0).isJsonArray();
            if (nested) {
                if (a.size() != rows) {
                    throw new ToolError("'" + name + "' has " + rows + " rows but 'value' has " + a.size() + ".");
                }
                for (int i = 0; i < rows; i++) {
                    JsonArray rowIn = a.get(i).getAsJsonArray();
                    if (rowIn.size() != cols) {
                        throw new ToolError("'" + name + "' has " + cols + " columns but row " + i + " has " + rowIn.size() + ".");
                    }
                    for (int j = 0; j < cols; j++) {
                        target[i][j] = rowIn.get(j).getAsDouble();
                        set[i][j] = true;
                    }
                }
            } else {
                if (a.size() != rows * cols || (rows > 1 && cols > 1)) {
                    throw new ToolError("'" + name + "' is " + rows + "x" + cols + "; 'value' must be "
                            + (rows > 1 && cols > 1 ? rows + " rows of " + cols + " numbers" : (rows * cols) + " numbers") + ".");
                }
                for (int k = 0; k < a.size(); k++) {
                    int i = cols == 1 ? k : 0;
                    int j = cols == 1 ? 0 : k;
                    target[i][j] = a.get(k).getAsDouble();
                    set[i][j] = true;
                }
            }
        }
        if (cells != null) {
            for (JsonElement e : cells) {
                JsonObject cell = e.getAsJsonObject();
                int i;
                int j;
                if (cell.has("index")) {
                    int k = cell.get("index").getAsInt();
                    i = cols == 1 ? k : 0;
                    j = cols == 1 ? 0 : k;
                    if (rows > 1 && cols > 1) {
                        throw new ToolError("'" + name + "' is two-dimensional: give 'row' and 'col' for each cell.");
                    }
                } else {
                    i = cell.has("row") ? cell.get("row").getAsInt() : 0;
                    j = cell.has("col") ? cell.get("col").getAsInt() : 0;
                }
                if (i < 0 || j < 0 || i >= rows || j >= cols) {
                    throw new ToolError("Cell [" + i + "][" + j + "] is outside '" + name + "' (" + rows + "x" + cols + ", zero-based).");
                }
                if (!cell.has("value")) {
                    throw new ToolError("Each cell needs a 'value'.");
                }
                target[i][j] = cell.get("value").getAsDouble();
                set[i][j] = true;
            }
        }
        // Validate every cell first so a bad one can't leave a half-written table.
        for (int i = 0; i < rows; i++) {
            double lo = safe(rowMin(m, i));
            double hi = safe(rowMax(m, i));
            for (int j = 0; j < cols; j++) {
                if (!set[i][j]) {
                    continue;
                }
                double v = target[i][j];
                if (Double.isNaN(v) || (!Double.isNaN(lo) && v < lo) || (!Double.isNaN(hi) && v > hi)) {
                    throw new ToolError("Value " + v + " for '" + name + "' cell [" + i + "][" + j + "] is outside "
                            + Json.num(lo, m.v()) + " to " + Json.num(hi, m.v()) + ". Nothing was changed.");
                }
            }
        }
        JsonArray changes = new JsonArray();
        int digits = m.v();
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                if (set[i][j] && target[i][j] != before[i][j]) {
                    m.a(img, target[i][j], i, j);
                }
            }
        }
        double[][] after = m.i(img);
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                if (after[i][j] != before[i][j]) {
                    res.changed++;
                    if (changes.size() < 300) {
                        JsonObject ch = new JsonObject();
                        ch.addProperty("row", i);
                        ch.addProperty("col", j);
                        ch.add("old", Json.num(before[i][j], digits));
                        ch.add("new", Json.num(after[i][j], digits));
                        changes.add(ch);
                    }
                }
            }
        }
        res.json.addProperty("cells_changed", res.changed);
        res.json.add("changes", changes);
    }

    private static DoubleCall rowMin(G.aM m, int row) {
        return () -> m.a(row);
    }

    private static DoubleCall rowMax(G.aM m, int row) {
        return () -> m.b(row);
    }

    public static List<String> undoRedo(G.R c, boolean undo) {
        G.Y img = c.p();
        G.Y before = img.a();
        if (undo) {
            img.c();
        } else {
            img.d();
        }
        List<String> names = new ArrayList<>();
        for (Object x : new G.z(bH.ac.a().b()).a(c, img, before)) {
            names.add(((G.aM) x).aL());
        }
        return names;
    }

    public static final class UiIndex {
        public static final class Field {
            public String label;
            public String dialog;
            public String dialogTitle;
        }

        public final Map<String, Field> fields = new HashMap<>();
    }

    private static final Map<G.R, UiIndex> UI_INDEX = Collections.synchronizedMap(new WeakHashMap<>());

    public static UiIndex uiIndex(G.R c) {
        UiIndex idx = UI_INDEX.get(c);
        if (idx != null) {
            return idx;
        }
        idx = new UiIndex();
        try {
            Iterator<?> it = c.e().d();
            while (it.hasNext()) {
                G.bv panel = (G.bv) it.next();
                String title = panelTitle(panel);
                Iterator<?> fields = panel.F();
                while (fields.hasNext()) {
                    Object f = fields.next();
                    if (!(f instanceof G.bq)) {
                        continue;
                    }
                    G.bq field = (G.bq) f;
                    String setting = field.b();
                    if (setting == null || setting.isEmpty()) {
                        continue;
                    }
                    UiIndex.Field existing = idx.fields.get(setting);
                    String label = cleanLabel(field.l());
                    if (existing == null || ((existing.label == null || existing.label.isEmpty()) && !label.isEmpty())) {
                        UiIndex.Field nf = new UiIndex.Field();
                        nf.label = label;
                        nf.dialog = panel.aL();
                        nf.dialogTitle = title;
                        idx.fields.put(setting, nf);
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("tsmcp: building UI index failed: " + e);
        }
        UI_INDEX.put(c, idx);
        return idx;
    }

    public static String cleanLabel(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        while (t.startsWith("#") || t.startsWith("!")) {
            t = t.substring(1).trim();
        }
        return t;
    }

    public static String panelTitle(G.bv panel) {
        try {
            String t = panel.M();
            return t == null ? "" : t;
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean condition(G.R c, String expr) {
        if (expr == null || expr.trim().isEmpty()) {
            return true;
        }
        try {
            return bH.p.a(expr, c);
        } catch (Exception e) {
            return true;
        }
    }

    public static JsonArray menus(G.R c, boolean includeHidden) {
        JsonArray out = new JsonArray();
        Iterator<?> it = c.e().b();
        while (it.hasNext()) {
            JsonObject m = menuItem(c, (G.aA) it.next(), includeHidden);
            if (m != null) {
                out.add(m);
            }
        }
        return out;
    }

    private static JsonObject menuItem(G.R c, G.aA item, boolean includeHidden) {
        if (item.c()) {
            return null;
        }
        boolean visible = condition(c, item.i());
        boolean enabled = condition(c, item.aJ());
        if (!includeHidden && !visible) {
            return null;
        }
        JsonObject o = new JsonObject();
        o.addProperty("label", cleanLabel(item.e()).replace("&", ""));
        if (item.d() != null && !item.d().isEmpty()) {
            o.addProperty("target", item.d());
        }
        if (!enabled) {
            o.addProperty("enabled", false);
        }
        if (!visible) {
            o.addProperty("visible", false);
        }
        if (item.b()) {
            JsonArray kids = new JsonArray();
            Iterator<?> it = item.a();
            while (it.hasNext()) {
                JsonObject k = menuItem(c, (G.aA) it.next(), includeHidden);
                if (k != null) {
                    kids.add(k);
                }
            }
            o.add("items", kids);
        }
        return o;
    }

    public static G.bv panel(G.R c, String name) throws ToolError {
        G.bv p = c.e().c(name);
        if (p == null) {
            throw new ToolError("No dialog, table or curve named '" + name + "'. Use list_menus or search_settings to find it.");
        }
        return p;
    }

    public static String panelKind(G.bv p) {
        if (p instanceof G.be) {
            return "table";
        }
        if (p instanceof G.bm) {
            return "curve";
        }
        return "dialog";
    }

    public static JsonObject describePanel(G.R c, G.bv p, int depth) {
        JsonObject o = new JsonObject();
        o.addProperty("name", p.aL());
        String kind = panelKind(p);
        o.addProperty("kind", kind);
        String title = panelTitle(p);
        if (!title.isEmpty()) {
            o.addProperty("title", title);
        }
        if (!condition(c, p.aJ())) {
            o.addProperty("enabled", false);
        }
        if (!"dialog".equals(kind)) {
            return o;
        }
        JsonArray fields = new JsonArray();
        JsonArray panels = new JsonArray();
        collectPanel(c, p, depth, fields, panels);
        if (fields.size() > 0) {
            o.add("fields", fields);
        }
        if (panels.size() > 0) {
            o.add("panels", panels);
        }
        return o;
    }

    private static void collectPanel(G.R c, G.bv p, int depth, JsonArray fields, JsonArray panels) {
        Iterator<?> it = p.F();
        while (it.hasNext()) {
            JsonObject fo = describeField(c, it.next());
            if (fo != null) {
                fields.add(fo);
            }
        }
        Iterator<?> kids = p.K();
        while (kids.hasNext()) {
            G.bv kid = (G.bv) kids.next();
            String name = kid.aL();
            if (name == null || name.isEmpty()) {
                collectPanel(c, kid, depth, fields, panels);
            } else if (depth > 0) {
                panels.add(describePanel(c, kid, depth - 1));
            } else {
                JsonObject ref = new JsonObject();
                ref.addProperty("name", name);
                ref.addProperty("kind", panelKind(kid));
                String title = panelTitle(kid);
                if (!title.isEmpty()) {
                    ref.addProperty("title", title);
                }
                panels.add(ref);
            }
        }
    }

    private static JsonObject describeField(G.R c, Object f) {
        JsonObject fo = new JsonObject();
        if (f instanceof G.bq) {
            G.bq field = (G.bq) f;
            String label = cleanLabel(field.l());
            String setting = field.b();
            if ((setting == null || setting.isEmpty()) && label.isEmpty()) {
                return null;
            }
            if (!label.isEmpty()) {
                fo.addProperty("label", label);
            }
            if (setting != null && !setting.isEmpty()) {
                fo.addProperty("setting", setting);
                G.aM m = c.c(setting);
                if (m != null) {
                    if (!"array".equals(m.i())) {
                        fo.add("value", value(c, m));
                    }
                    String units = safeUnits(m);
                    if (units != null && !units.isEmpty()) {
                        fo.addProperty("units", units);
                    }
                }
            }
            if (!condition(c, field.aJ())) {
                fo.addProperty("enabled", false);
            }
            if (!condition(c, field.m())) {
                fo.addProperty("visible", false);
            }
            return fo;
        }
        if (f instanceof G.bl) {
            G.bl button = (G.bl) f;
            fo.addProperty("label", cleanLabel(button.l()));
            fo.addProperty("command", button.a());
            if (!condition(c, button.aJ())) {
                fo.addProperty("enabled", false);
            }
            return fo;
        }
        return null;
    }

    public static List<G.bv> allPanels(G.R c) {
        List<G.bv> out = new ArrayList<>();
        Iterator<?> it = c.e().d();
        while (it.hasNext()) {
            out.add((G.bv) it.next());
        }
        return out;
    }

    public static List<G.be> tables(G.R c) {
        List<G.be> out = new ArrayList<>();
        Iterator<?> it = c.n();
        while (it.hasNext()) {
            out.add((G.be) it.next());
        }
        return out;
    }

    public static G.be table(G.R c, String name) throws ToolError {
        G.be t = c.f(name);
        if (t == null) {
            for (G.be x : tables(c)) {
                if (name.equals(tableView(x).getZParameterName())) {
                    return x;
                }
            }
            throw new ToolError("No table named '" + name + "'. Use list_tables.");
        }
        return t;
    }

    public static com.efiAnalytics.plugin.ecu.UiTable tableView(G.be table) {
        return bl.q.a(table);
    }

    public static List<G.bm> curves(G.R c) {
        List<G.bm> out = new ArrayList<>();
        for (G.bv p : allPanels(c)) {
            if (p instanceof G.bm) {
                out.add((G.bm) p);
            }
        }
        return out;
    }

    public static com.efiAnalytics.plugin.ecu.UiCurve curveView(G.bm curve) {
        return bl.g.a(curve);
    }

    public static List<G.aH> channels(G.R c) {
        List<G.aH> out = new ArrayList<>();
        Iterator<?> it = c.q();
        while (it.hasNext()) {
            out.add((G.aH) it.next());
        }
        return out;
    }

    public static G.aH channel(G.R c, String name) {
        return c.g(name);
    }

    public static JsonObject describeChannel(G.aH h) {
        JsonObject o = new JsonObject();
        o.addProperty("name", h.aL());
        String units = h.e();
        if (units != null && !units.isEmpty()) {
            o.addProperty("units", units);
        }
        if ("formula".equals(h.b())) {
            o.addProperty("formula", h.k());
        }
        return o;
    }

    public static int channelDigits(G.aH h) {
        try {
            int digits = h.d();
            return digits < 0 ? 3 : Math.max(digits, 1) + 1;
        } catch (Exception e) {
            return 3;
        }
    }

    public static double lastValue(G.aH h) {
        try {
            return h.o();
        } catch (Exception e) {
            return Double.NaN;
        }
    }

    public static List<String> activeChannels(G.R c) {
        List<String> out = new ArrayList<>();
        try {
            Map<?, ?> m = G.cu.a().a(c.c());
            if (m != null) {
                for (Object k : m.keySet()) {
                    out.add(String.valueOf(k));
                }
            }
        } catch (Exception e) {
        }
        return out;
    }

    public interface ChannelSink {
        void value(String channel, double v);
    }

    public static Object subscribe(G.R c, String channel, ChannelSink sink) throws Exception {
        G.cq listener = (name, v) -> sink.value(name, v);
        G.cu.a().a(c.c(), channel, listener);
        return listener;
    }

    public static void unsubscribe(Object handle) {
        try {
            G.cu.a().a((G.cq) handle);
        } catch (Exception e) {
        }
    }

    public static double evaluate(G.R c, String expr) throws Exception {
        return G.i.a(expr, (G.aI) c);
    }

    public static Map<String, String> controllerCommands(G.R c) {
        Map<String, String> out = new LinkedHashMap<>();
        G.F def = c.O();
        for (Object nameObj : def.d()) {
            String name = String.valueOf(nameObj);
            String label = "";
            try {
                G.G cmd = def.b(name);
                if (cmd != null && cmd.b() != null) {
                    label = cmd.b();
                }
            } catch (Exception e) {
            }
            out.put(name, label);
        }
        return out;
    }

    public static void sendControllerCommand(G.R c, String name) throws Exception {
        List<?> parts = G.m.b(c.O(), name);
        if (parts == null || parts.isEmpty()) {
            throw new ToolError("No controller command named '" + name + "'. Use list_controller_commands.");
        }
        G.m instruction;
        if (parts.size() > 1) {
            @SuppressWarnings({"unchecked", "rawtypes"})
            G.m combined = G.m.a(c.O(), (List) parts);
            instruction = combined;
        } else {
            instruction = (G.m) parts.get(0);
        }
        c.C().b(instruction);
    }

    public static int[] rawCommand(G.R c, int[] payload, int replyLength, int timeoutMs) throws Exception {
        G.m instruction = G.m.a(c.O(), payload);
        instruction.b(replyLength);
        instruction.a(timeoutMs);
        CompletableFuture<G.o> done = new CompletableFuture<>();
        instruction.b(new G.n() {
            @Override
            public void e() {
            }

            @Override
            public void a(double progress) {
            }

            @Override
            public void a(G.o result) {
                done.complete(result);
            }
        });
        c.C().b(instruction);
        G.o result = done.get(timeoutMs + 5000L, TimeUnit.MILLISECONDS);
        if (result.a() != 1) {
            throw new ToolError("Controller did not accept the command: " + result.c());
        }
        int[] reply = result.e();
        return reply == null ? new int[0] : reply;
    }

    public static void saveTuneCopy(G.R c, File target) throws Exception {
        new W.aa().a(c, target.getAbsolutePath(), (W.A) new n.o());
    }

    public static File saveCurrentTune(G.R c) {
        return aP.f.a().a(c, true);
    }

    public static File createRestorePoint(G.R c, String note) {
        if (!feature(FEATURE_RESTORE_POINTS) || aE.a.A() == null) {
            return null;
        }
        return aP.f.a().d(c, note);
    }

    public static void loadTune(G.R c, File source) throws Exception {
        new W.aa().a(c, source.getAbsolutePath());
    }

    public static JsonArray compareWithFile(G.R c, File other, int limit) throws Exception {
        G.Y copy = c.h().a();
        G.R clone = c.a(copy);
        new W.aa().a(clone, other.getAbsolutePath());
        List<?> diffs = new G.z(bH.ac.a().b()).a(c, c.h(), copy);
        JsonArray out = new JsonArray();
        for (Object x : diffs) {
            G.aM m = (G.aM) x;
            JsonObject o = new JsonObject();
            o.addProperty("name", m.aL());
            UiIndex.Field f = uiIndex(c).fields.get(m.aL());
            if (f != null && f.label != null && !f.label.isEmpty()) {
                o.addProperty("label", f.label);
            }
            if ("array".equals(m.i())) {
                double[][] mine = m.i(c.h());
                double[][] theirs = m.i(copy);
                int differing = 0;
                JsonArray cells = new JsonArray();
                for (int i = 0; i < mine.length; i++) {
                    for (int j = 0; j < mine[i].length; j++) {
                        if (mine[i][j] != theirs[i][j]) {
                            differing++;
                            if (cells.size() < 40) {
                                JsonObject cell = new JsonObject();
                                cell.addProperty("row", i);
                                cell.addProperty("col", j);
                                cell.add("current", Json.num(mine[i][j], m.v()));
                                cell.add("file", Json.num(theirs[i][j], m.v()));
                                cells.add(cell);
                            }
                        }
                    }
                }
                o.addProperty("cells_different", differing);
                o.add("cells", cells);
            } else {
                o.add("current", value(c, m));
                o.add("file", valueIn(m, copy));
            }
            out.add(o);
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    private static JsonElement valueIn(G.aM m, G.Y img) {
        try {
            if ("bits".equals(m.i())) {
                return new com.google.gson.JsonPrimitive(unquote(m.f(img)));
            }
            if ("string".equals(m.i())) {
                return new com.google.gson.JsonPrimitive(String.valueOf(m.d(img)));
            }
            return Json.num(m.j(img), m.v());
        } catch (Exception e) {
            return com.google.gson.JsonNull.INSTANCE;
        }
    }

    public static boolean logging() {
        try {
            ac.h logger = ac.h.k();
            return logger != null && logger.u();
        } catch (Exception e) {
            return false;
        }
    }

    public static String logFile() {
        try {
            ac.h logger = ac.h.k();
            return logger == null ? null : logger.n();
        } catch (Exception e) {
            return null;
        }
    }

    public static void startLog(String path) throws Exception {
        if (!feature(FEATURE_DATALOG)) {
            throw new ToolError("Data logging is not enabled in this edition of TunerStudio.");
        }
        if (path == null) {
            aP.f.a().o();
        } else {
            aP.f.a().g(path);
        }
    }

    public static void stopLog() {
        aP.f.a().q();
    }

    public static void markLog(String comment) {
        ac.h logger = ac.h.k();
        if (logger != null && comment != null && !comment.isEmpty()) {
            logger.d(comment);
        } else {
            aP.f.a().p();
        }
    }
}
