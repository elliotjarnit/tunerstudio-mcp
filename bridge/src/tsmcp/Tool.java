package tsmcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public final class Tool {
    public interface Handler {
        JsonElement call(JsonObject args) throws Exception;
    }

    public enum Kind {
        READ,
        ACTION,
        WRITE
    }

    public final String name;
    public final String description;
    public final Kind kind;
    private final JsonObject properties = new JsonObject();
    private final JsonArray required = new JsonArray();
    private Handler handler;

    public Tool(String name, Kind kind, String description) {
        this.name = name;
        this.kind = kind;
        this.description = description;
    }

    private Tool prop(String key, String type, String desc, boolean req) {
        JsonObject p = new JsonObject();
        p.addProperty("type", type);
        p.addProperty("description", desc);
        properties.add(key, p);
        if (req) {
            required.add(key);
        }
        return this;
    }

    public Tool str(String key, String desc) {
        return prop(key, "string", desc, false);
    }

    public Tool strReq(String key, String desc) {
        return prop(key, "string", desc, true);
    }

    public Tool num(String key, String desc) {
        return prop(key, "number", desc, false);
    }

    public Tool integer(String key, String desc) {
        return prop(key, "integer", desc, false);
    }

    public Tool bool(String key, String desc) {
        return prop(key, "boolean", desc, false);
    }

    public Tool strList(String key, String desc, boolean req) {
        prop(key, "array", desc, req);
        JsonObject items = new JsonObject();
        items.addProperty("type", "string");
        properties.getAsJsonObject(key).add("items", items);
        return this;
    }

    public Tool any(String key, String desc, boolean req) {
        JsonObject p = new JsonObject();
        p.addProperty("description", desc);
        properties.add(key, p);
        if (req) {
            required.add(key);
        }
        return this;
    }

    public Tool objList(String key, String desc, boolean req) {
        prop(key, "array", desc, req);
        JsonObject items = new JsonObject();
        items.addProperty("type", "object");
        properties.getAsJsonObject(key).add("items", items);
        return this;
    }

    public Tool handler(Handler h) {
        this.handler = h;
        return this;
    }

    public JsonElement call(JsonObject args) throws Exception {
        return handler.call(args);
    }

    public JsonObject describe() {
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("description", description);
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        if (required.size() > 0) {
            schema.add("required", required);
        }
        o.add("inputSchema", schema);
        JsonObject ann = new JsonObject();
        ann.addProperty("readOnlyHint", kind == Kind.READ);
        ann.addProperty("destructiveHint", kind == Kind.WRITE);
        ann.addProperty("openWorldHint", false);
        o.add("annotations", ann);
        return o;
    }
}
