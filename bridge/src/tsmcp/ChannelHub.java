package tsmcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Firmware only sends runtime bytes TunerStudio asks for, so channels are subscribed like a gauge to stay fresh.
public final class ChannelHub {
    private static final long IDLE_MS = 10 * 60 * 1000L;

    private static final class Sub {
        final Object handle;
        volatile double value = Double.NaN;
        volatile long updatedAt;
        volatile long usedAt;

        Sub(Object handle) {
            this.handle = handle;
        }
    }

    public static final class Reading {
        public double value;
        public long ageMs;
    }

    private final Map<String, Sub> subs = new ConcurrentHashMap<>();
    private String configName = "";

    public synchronized List<String> ensure(G.R c, List<String> names) throws Exception {
        String cfg = Ts.configName(c);
        if (!cfg.equals(configName)) {
            subs.clear();
            configName = cfg;
        }
        long now = System.currentTimeMillis();
        List<String> added = new ArrayList<>();
        for (String name : names) {
            Sub s = subs.get(name);
            if (s == null) {
                if (Ts.channel(c, name) == null) {
                    throw new ToolError("No output channel named '" + name + "'. Use list_channels to find the right name.");
                }
                final Sub[] holder = new Sub[1];
                Object handle = Ts.subscribe(c, name, (ch, v) -> {
                    Sub target = holder[0];
                    if (target != null) {
                        target.value = v;
                        target.updatedAt = System.currentTimeMillis();
                    }
                });
                s = new Sub(handle);
                holder[0] = s;
                subs.put(name, s);
                added.add(name);
            }
            s.usedAt = now;
        }
        prune(now);
        return added;
    }

    private void prune(long now) {
        for (Map.Entry<String, Sub> e : subs.entrySet()) {
            if (now - e.getValue().usedAt > IDLE_MS) {
                Ts.unsubscribe(e.getValue().handle);
                subs.remove(e.getKey());
            }
        }
    }

    public boolean awaitFresh(List<String> names, long since, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            boolean all = true;
            for (String name : names) {
                Sub s = subs.get(name);
                if (s == null || s.updatedAt < since) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
            if (System.currentTimeMillis() >= deadline) {
                return false;
            }
            Thread.sleep(15);
        }
    }

    public Reading read(G.R c, String name) {
        Reading out = new Reading();
        Sub s = subs.get(name);
        long now = System.currentTimeMillis();
        if (s != null && s.updatedAt > 0) {
            out.value = s.value;
            out.ageMs = now - s.updatedAt;
        } else {
            G.aH h = Ts.channel(c, name);
            out.value = h == null ? Double.NaN : Ts.lastValue(h);
            out.ageMs = -1;
        }
        return out;
    }

    public int subscriptionCount() {
        return subs.size();
    }
}
