package tsmcp;

import com.efiAnalytics.plugin.ApplicationPlugin;
import com.efiAnalytics.plugin.ecu.ControllerAccess;
import java.awt.BorderLayout;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextArea;

public class BridgePlugin implements ApplicationPlugin {
    public BridgePlugin() {
        Bridge.ensureStarted();
    }

    @Override
    public String getIdName() {
        return "tsMcpBridge";
    }

    @Override
    public int getPluginType() {
        return PERSISTENT_DIALOG_PANEL;
    }

    @Override
    public String getDisplayName() {
        return "MCP Bridge";
    }

    @Override
    public String getDescription() {
        return "Serves the Model Context Protocol on localhost so an AI client can read and tune this controller.";
    }

    @Override
    public void initialize(ControllerAccess controllerAccess) {
        Bridge.ensureStarted();
    }

    @Override
    public boolean displayPlugin(String controllerSignature) {
        return true;
    }

    @Override
    public boolean isMenuEnabled() {
        return true;
    }

    @Override
    public String getAuthor() {
        return "tunerstudio-mcp";
    }

    @Override
    public JComponent getPluginPanel() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JTextArea text = new JTextArea(Bridge.statusText());
        text.setEditable(false);
        text.setOpaque(false);
        p.add(text, BorderLayout.CENTER);
        return p;
    }

    @Override
    public void close() {
    }

    @Override
    public String getHelpUrl() {
        return "";
    }

    @Override
    public String getVersion() {
        return McpServer.SERVER_VERSION;
    }

    @Override
    public double getRequiredPluginSpec() {
        return 1.0;
    }
}
