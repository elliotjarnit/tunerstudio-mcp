package tsmcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

public final class Args {
    private Args() {
    }

    public static boolean has(JsonObject a, String key) {
        return a != null && a.has(key) && !a.get(key).isJsonNull();
    }

    public static String str(JsonObject a, String key, String def) {
        if (!has(a, key)) {
            return def;
        }
        JsonElement e = a.get(key);
        if (!e.isJsonPrimitive()) {
            return def;
        }
        return e.getAsString();
    }

    public static String strReq(JsonObject a, String key) throws ToolError {
        String s = str(a, key, null);
        if (s == null || s.isEmpty()) {
            throw new ToolError("Missing required argument '" + key + "'.");
        }
        return s;
    }

    public static double num(JsonObject a, String key, double def) throws ToolError {
        if (!has(a, key)) {
            return def;
        }
        try {
            return a.get(key).getAsDouble();
        } catch (Exception e) {
            throw new ToolError("Argument '" + key + "' must be a number.");
        }
    }

    public static int integer(JsonObject a, String key, int def) throws ToolError {
        return (int) Math.round(num(a, key, def));
    }

    public static boolean bool(JsonObject a, String key, boolean def) {
        if (!has(a, key)) {
            return def;
        }
        try {
            return a.get(key).getAsBoolean();
        } catch (Exception e) {
            return def;
        }
    }

    public static List<String> strList(JsonObject a, String key) throws ToolError {
        List<String> out = new ArrayList<>();
        if (!has(a, key)) {
            return out;
        }
        JsonElement e = a.get(key);
        if (e.isJsonPrimitive()) {
            out.add(e.getAsString());
            return out;
        }
        if (!e.isJsonArray()) {
            throw new ToolError("Argument '" + key + "' must be an array of strings.");
        }
        for (JsonElement x : e.getAsJsonArray()) {
            out.add(x.getAsString());
        }
        return out;
    }

    public static JsonArray arr(JsonObject a, String key) throws ToolError {
        if (!has(a, key)) {
            return null;
        }
        if (!a.get(key).isJsonArray()) {
            throw new ToolError("Argument '" + key + "' must be an array.");
        }
        return a.getAsJsonArray(key);
    }
}
