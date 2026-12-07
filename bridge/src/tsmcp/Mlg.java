package tsmcp;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public final class Mlg {
    public static final class Field {
        public String name;
        public String units;
        public int type;
        public double scale = 1;
        public double transform;
        public int digits;
        int offset;
        int size;
    }

    public static final class Marker {
        public double time;
        public String text;
    }

    public interface RowSink {
        void row(double[] values);
    }

    public final List<Field> fields = new ArrayList<>();
    public final List<Marker> markers = new ArrayList<>();
    public int version;
    public long startedEpochSeconds;
    public int records;
    public int badChecksums;
    private final byte[] data;
    private int dataStart;
    private int recordLength;
    private int timeIndex = -1;

    private Mlg(byte[] data) {
        this.data = data;
    }

    public static Mlg open(File f) throws Exception {
        if (f.length() > 600L * 1024 * 1024) {
            throw new ToolError("Log file is too large to read in one go: " + f.length() + " bytes.");
        }
        Mlg m = new Mlg(Files.readAllBytes(f.toPath()));
        m.parseHeader();
        return m;
    }

    private static int typeSize(int type) throws ToolError {
        switch (type) {
            case 0:
            case 1:
            case 0x10:
                return 1;
            case 2:
            case 3:
            case 0x11:
                return 2;
            case 4:
            case 5:
            case 7:
            case 0x12:
                return 4;
            case 6:
                return 8;
            default:
                throw new ToolError("Unsupported field type " + type + " in log file.");
        }
    }

    private void parseHeader() throws ToolError {
        if (data.length < 24 || !new String(data, 0, 5, StandardCharsets.US_ASCII).equals("MLVLG")) {
            throw new ToolError("Not an MLG datalog (missing MLVLG header). Only binary .mlg logs are supported.");
        }
        ByteBuffer b = ByteBuffer.wrap(data);
        version = b.getShort(6);
        if (version != 1 && version != 2) {
            throw new ToolError("Unsupported MLG format version " + version + ".");
        }
        startedEpochSeconds = b.getInt(8) & 0xffffffffL;
        int pos = 12;
        pos += version == 2 ? 4 : 2;
        dataStart = b.getInt(pos);
        pos += 4;
        recordLength = b.getShort(pos) & 0xffff;
        pos += 2;
        int count = b.getShort(pos) & 0xffff;
        pos += 2;
        int entry = version == 2 ? 89 : 55;
        int offset = 0;
        for (int i = 0; i < count; i++) {
            int at = pos + i * entry;
            Field f = new Field();
            f.type = data[at] & 0xff;
            f.name = text(at + 1, 34);
            f.units = text(at + 35, 10);
            if (f.type < 0x10) {
                f.scale = b.getFloat(at + 46);
                f.transform = b.getFloat(at + 50);
                f.digits = data[at + 54];
            }
            f.size = typeSize(f.type);
            f.offset = offset;
            offset += f.size;
            if (f.name.equals("Time") && timeIndex < 0) {
                timeIndex = i;
            }
            fields.add(f);
        }
        if (offset != recordLength) {
            throw new ToolError("Log header is inconsistent (fields total " + offset + " bytes, record length " + recordLength + ").");
        }
    }

    private String text(int at, int max) {
        int end = at;
        while (end < at + max && end < data.length && data[end] != 0) {
            end++;
        }
        return new String(data, at, end - at, StandardCharsets.UTF_8).trim();
    }

    public int timeIndex() {
        return timeIndex;
    }

    public int indexOf(String name) {
        for (int i = 0; i < fields.size(); i++) {
            if (fields.get(i).name.equals(name)) {
                return i;
            }
        }
        for (int i = 0; i < fields.size(); i++) {
            if (fields.get(i).name.equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }

    public void scan(RowSink sink) {
        ByteBuffer b = ByteBuffer.wrap(data);
        int p = dataStart;
        records = 0;
        badChecksums = 0;
        markers.clear();
        double[] values = new double[fields.size()];
        double lastTime = 0;
        while (p + 4 <= data.length) {
            int block = data[p] & 0xff;
            if (block == 0) {
                int rec = p + 4;
                if (rec + recordLength + 1 > data.length) {
                    break;
                }
                int sum = 0;
                for (int i = 0; i < recordLength; i++) {
                    sum += data[rec + i];
                }
                if ((sum & 0xff) != (data[rec + recordLength] & 0xff)) {
                    badChecksums++;
                    p = rec + recordLength + 1;
                    continue;
                }
                for (int i = 0; i < values.length; i++) {
                    Field f = fields.get(i);
                    int at = rec + f.offset;
                    double raw;
                    switch (f.type) {
                        case 0:
                        case 0x10:
                            raw = data[at] & 0xff;
                            break;
                        case 1:
                            raw = data[at];
                            break;
                        case 2:
                        case 0x11:
                            raw = b.getShort(at) & 0xffff;
                            break;
                        case 3:
                            raw = b.getShort(at);
                            break;
                        case 4:
                        case 0x12:
                            raw = b.getInt(at) & 0xffffffffL;
                            break;
                        case 5:
                            raw = b.getInt(at);
                            break;
                        case 6:
                            raw = b.getLong(at);
                            break;
                        default:
                            raw = b.getFloat(at);
                            break;
                    }
                    values[i] = f.type < 0x10 ? (raw + f.transform) * f.scale : raw;
                }
                if (timeIndex >= 0) {
                    lastTime = values[timeIndex];
                }
                records++;
                sink.row(values);
                p = rec + recordLength + 1;
            } else if (block == 1) {
                if (p + 54 > data.length) {
                    break;
                }
                Marker m = new Marker();
                m.time = lastTime;
                m.text = text(p + 4, 50);
                markers.add(m);
                p += 54;
            } else {
                break;
            }
        }
    }
}
