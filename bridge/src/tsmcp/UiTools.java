package tsmcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

final class UiTools {
    private UiTools() {
    }

    static void register(McpServer s) {
        s.add(new Tool("get_open_dialogs", Tool.Kind.READ,
                "Dialogs TunerStudio currently has open and is waiting on, with their text and buttons. "
                        + "get_status lists their titles; use this to read one before answering it.")
                .handler(a -> {
                    JsonObject o = new JsonObject();
                    o.add("dialogs", Ts.edt(() -> describeAll(true)));
                    return o;
                }));

        s.add(new Tool("click_dialog_button", Tool.Kind.WRITE,
                "Press a button in an open TunerStudio dialog, as the user would. Some buttons change the controller "
                        + "(for example 'Send Current TunerStudio Settings' in the Difference Report writes the whole "
                        + "tune to the ECU), so only press what the user asked for.")
                .strReq("dialog", "Dialog title from get_open_dialogs.")
                .strReq("button", "Button text from get_open_dialogs.")
                .bool("confirm", "Must be true: confirms the user asked for this choice.")
                .handler(a -> {
                    String title = Args.strReq(a, "dialog");
                    String button = Args.strReq(a, "button");
                    if (!Args.bool(a, "confirm", false)) {
                        throw new ToolError("Pass confirm=true only when the user chose '" + button + "'.");
                    }
                    Ts.edt(() -> {
                        AbstractButton target = find(title, button);
                        SwingUtilities.invokeLater(target::doClick);
                        return true;
                    });
                    Thread.sleep(400);
                    JsonObject o = new JsonObject();
                    o.addProperty("clicked", button);
                    o.add("dialogs_open_now", Ts.edt(() -> describeAll(false)));
                    Bridge.audit.record("click_dialog_button", o);
                    return o;
                }));
    }

    static JsonArray openDialogTitles() {
        try {
            return Ts.edt(() -> {
                JsonArray out = new JsonArray();
                for (Dialog d0 : dialogs()) {
                    out.add(title(d0));
                }
                return out;
            });
        } catch (Exception e) {
            return new JsonArray();
        }
    }

    private static List<Dialog> dialogs() {
        List<Dialog> out = new ArrayList<>();
        for (Window w : Window.getWindows()) {
            if (w instanceof Dialog && w.isShowing()) {
                out.add((Dialog) w);
            }
        }
        return out;
    }

    private static String title(Dialog d0) {
        String t = d0.getTitle();
        return t == null || t.isEmpty() ? "(untitled)" : t;
    }

    private static JsonArray describeAll(boolean withText) {
        JsonArray out = new JsonArray();
        for (Dialog d0 : dialogs()) {
            JsonObject o = new JsonObject();
            o.addProperty("title", title(d0));
            o.addProperty("modal", d0.isModal());
            List<String> text = new ArrayList<>();
            List<String> buttons = new ArrayList<>();
            walk(d0, text, buttons);
            if (withText) {
                StringBuilder sb = new StringBuilder();
                for (String line : text) {
                    if (sb.length() + line.length() > 1500) {
                        sb.append(" …");
                        break;
                    }
                    sb.append(sb.length() == 0 ? "" : " | ").append(line);
                }
                o.addProperty("text", sb.toString());
            }
            o.add("buttons", Json.strings(buttons));
            out.add(o);
        }
        return out;
    }

    private static void walk(Component comp, List<String> text, List<String> buttons) {
        if (!comp.isVisible()) {
            return;
        }
        if (comp instanceof AbstractButton && !(comp instanceof JCheckBox) && !(comp instanceof JRadioButton)
                && !(comp instanceof JToggleButton)) {
            String label = plain(((AbstractButton) comp).getText());
            if (!label.isEmpty() && comp.isEnabled() && !buttons.contains(label)) {
                buttons.add(label);
            }
        } else if (comp instanceof JLabel) {
            String label = plain(((JLabel) comp).getText());
            if (label.length() > 2 && text.size() < 60) {
                text.add(label);
            }
        } else if (comp instanceof JTextComponent && !((JTextComponent) comp).isEditable()) {
            String body = plain(((JTextComponent) comp).getText());
            if (body.length() > 2 && text.size() < 60) {
                text.add(body);
            }
        }
        if (comp instanceof Container) {
            for (Component child : ((Container) comp).getComponents()) {
                walk(child, text, buttons);
            }
        }
    }

    private static String plain(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("(?is)<br\\s*/?>", " ").replaceAll("(?s)<[^>]*>", "").replace("&nbsp;", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private static AbstractButton find(String title, String button) throws ToolError {
        List<String> titles = new ArrayList<>();
        for (Dialog d0 : dialogs()) {
            titles.add(title(d0));
            if (!title(d0).equalsIgnoreCase(title.trim())) {
                continue;
            }
            AbstractButton b = findButton(d0, button.trim());
            if (b != null) {
                return b;
            }
            List<String> buttons = new ArrayList<>();
            walk(d0, new ArrayList<>(), buttons);
            throw new ToolError("Dialog '" + title + "' has no enabled button '" + button + "'. Buttons: " + buttons);
        }
        throw new ToolError("No open dialog titled '" + title + "'. Open dialogs: " + titles);
    }

    private static AbstractButton findButton(Component comp, String label) {
        if (!comp.isVisible()) {
            return null;
        }
        if (comp instanceof AbstractButton && comp.isEnabled()
                && plain(((AbstractButton) comp).getText()).equalsIgnoreCase(label)) {
            return (AbstractButton) comp;
        }
        if (comp instanceof Container) {
            for (Component child : ((Container) comp).getComponents()) {
                AbstractButton b = findButton(child, label);
                if (b != null) {
                    return b;
                }
            }
        }
        return null;
    }
}
