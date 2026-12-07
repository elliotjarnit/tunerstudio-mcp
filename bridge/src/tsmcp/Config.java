package tsmcp;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Properties;

public final class Config {
    public final File dir;
    public int port = 8765;
    public String bind = "127.0.0.1";
    public String token = "";
    public boolean readOnly = false;
    public boolean allowControllerCommands = true;
    public boolean allowTuneLoad = true;
    public boolean allowRawCommands = false;
    public boolean autoRestorePoint = true;

    private Config(File dir) {
        this.dir = dir;
    }

    public static Config load() {
        File dir = new File(System.getProperty("user.home"),
                ".efiAnalytics" + File.separator + "TunerStudio" + File.separator + "mcp-bridge");
        Config c = new Config(dir);
        File f = new File(dir, "config.properties");
        Properties p = new Properties();
        if (f.isFile()) {
            try (InputStream in = new FileInputStream(f)) {
                p.load(in);
            } catch (Exception e) {
                System.out.println("tsmcp: could not read " + f + ": " + e);
            }
        }
        c.port = Integer.parseInt(get(p, "port", String.valueOf(c.port)).trim());
        c.bind = get(p, "bind", c.bind).trim();
        c.token = get(p, "token", c.token).trim();
        c.readOnly = flag(p, "readOnly", c.readOnly);
        c.allowControllerCommands = flag(p, "allowControllerCommands", c.allowControllerCommands);
        c.allowTuneLoad = flag(p, "allowTuneLoad", c.allowTuneLoad);
        c.allowRawCommands = flag(p, "allowRawCommands", c.allowRawCommands);
        c.autoRestorePoint = flag(p, "autoRestorePoint", c.autoRestorePoint);
        if (!f.isFile()) {
            c.writeDefaults(f);
        }
        return c;
    }

    private static String get(Properties p, String key, String def) {
        String sys = System.getProperty("tsmcp." + key);
        if (sys != null) {
            return sys;
        }
        return p.getProperty(key, def);
    }

    private static boolean flag(Properties p, String key, boolean def) {
        return Boolean.parseBoolean(get(p, key, String.valueOf(def)).trim());
    }

    private void writeDefaults(File f) {
        try {
            dir.mkdirs();
            Properties p = new Properties();
            p.setProperty("port", String.valueOf(port));
            p.setProperty("bind", bind);
            p.setProperty("token", token);
            p.setProperty("readOnly", String.valueOf(readOnly));
            p.setProperty("allowControllerCommands", String.valueOf(allowControllerCommands));
            p.setProperty("allowTuneLoad", String.valueOf(allowTuneLoad));
            p.setProperty("allowRawCommands", String.valueOf(allowRawCommands));
            p.setProperty("autoRestorePoint", String.valueOf(autoRestorePoint));
            try (OutputStream out = new FileOutputStream(f)) {
                p.store(out, "TunerStudio MCP bridge settings. Restart TunerStudio after editing.");
            }
        } catch (Exception e) {
            System.out.println("tsmcp: could not write default config: " + e);
        }
    }
}
