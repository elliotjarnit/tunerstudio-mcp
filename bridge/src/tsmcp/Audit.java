package tsmcp;

import com.google.gson.JsonObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public final class Audit {
    private final File file;

    public Audit(File dir) {
        this.file = new File(dir, "audit.jsonl");
    }

    public File file() {
        return file;
    }

    public synchronized void record(String action, JsonObject detail) {
        try {
            file.getParentFile().mkdirs();
            JsonObject line = new JsonObject();
            line.addProperty("time", OffsetDateTime.now().toString());
            line.addProperty("action", action);
            line.add("detail", detail);
            try (Writer w = new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8)) {
                w.write(line.toString());
                w.write("\n");
            }
        } catch (Exception e) {
            System.out.println("tsmcp: audit write failed: " + e);
        }
    }

    public synchronized List<String> tail(int limit) {
        List<String> out = new ArrayList<>();
        try {
            if (!file.isFile()) {
                return out;
            }
            List<String> all = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            int from = Math.max(0, all.size() - limit);
            out.addAll(all.subList(from, all.size()));
        } catch (Exception e) {
            out.add("{\"error\":\"" + e + "\"}");
        }
        return out;
    }
}
