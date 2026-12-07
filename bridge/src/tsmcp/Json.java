package tsmcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Json {
    private Json() {
    }

    public static JsonElement num(double v, int digits) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return JsonNull.INSTANCE;
        }
        int d = Math.max(0, Math.min(digits, 9));
        BigDecimal b = BigDecimal.valueOf(v).setScale(d, RoundingMode.HALF_UP).stripTrailingZeros();
        if (b.scale() < 0) {
            b = b.setScale(0);
        }
        return new JsonPrimitive(b);
    }

    public static JsonElement num(double v) {
        return num(v, 4);
    }

    public static JsonArray row(double[] values, int digits) {
        JsonArray a = new JsonArray();
        for (double v : values) {
            a.add(num(v, digits));
        }
        return a;
    }

    public static JsonArray strings(Iterable<String> items) {
        JsonArray a = new JsonArray();
        for (String s : items) {
            a.add(s);
        }
        return a;
    }
}
