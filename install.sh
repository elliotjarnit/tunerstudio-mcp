#!/bin/sh
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
JAR=$HERE/bridge/build/tsmcp-bridge.jar
PLUGINS=$HOME/.efiAnalytics/TunerStudio/plugins

[ -f "$JAR" ] || "$HERE/build.sh"
mkdir -p "$PLUGINS"
cp "$JAR" "$PLUGINS/"
echo "Installed $PLUGINS/tsmcp-bridge.jar"
echo
echo "Next:"
echo "  1. Restart TunerStudio. Tools > TunerStudio Plug-ins > MCP Bridge shows the endpoint."
echo "  2. Register it with your MCP client, e.g.:"
echo "       claude mcp add --transport http tunerstudio http://127.0.0.1:8765/mcp"
echo
echo "Settings (port, read-only mode, what is allowed): ~/.efiAnalytics/TunerStudio/mcp-bridge/config.properties"
echo "To remove: delete $PLUGINS/tsmcp-bridge.jar and restart TunerStudio."
