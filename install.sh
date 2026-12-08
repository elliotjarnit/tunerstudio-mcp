#!/bin/sh
# Installs the TunerStudio MCP bridge plugin.
# Uses bridge/build/tsmcp-bridge.jar if you built it, otherwise downloads the prebuilt jar
# from the latest GitHub release. No JDK needed for the download path.
set -eu

REPO=elliotjarnit/tunerstudio-mcp
URL=${TSMCP_JAR_URL:-https://github.com/$REPO/releases/latest/download/tsmcp-bridge.jar}
PLUGINS=$HOME/.efiAnalytics/TunerStudio/plugins

HERE=$(cd "$(dirname "$0")" 2>/dev/null && pwd || echo .)
JAR=$HERE/bridge/build/tsmcp-bridge.jar

mkdir -p "$PLUGINS"
if [ "${1:-}" = "--from-source" ]; then
	"$HERE/build.sh"
fi
if [ -f "$JAR" ]; then
	cp "$JAR" "$PLUGINS/tsmcp-bridge.jar"
	echo "Installed local build to $PLUGINS/tsmcp-bridge.jar"
else
	echo "Downloading $URL"
	tmp="$PLUGINS/tsmcp-bridge.jar.part"
	if command -v curl > /dev/null 2>&1; then
		curl -fsSL "$URL" -o "$tmp" || ok=no
	elif command -v wget > /dev/null 2>&1; then
		wget -q "$URL" -O "$tmp" || ok=no
	else
		echo "Need curl or wget to download the plugin" >&2
		exit 1
	fi
	if [ "${ok:-yes}" = no ]; then
		rm -f "$tmp"
		echo "Download failed. To build from source instead (needs a JDK 17+): ./install.sh --from-source" >&2
		exit 1
	fi
	mv "$tmp" "$PLUGINS/tsmcp-bridge.jar"
	echo "Installed $PLUGINS/tsmcp-bridge.jar"
fi

echo
echo "Next:"
echo "  1. Restart TunerStudio. Tools > TunerStudio Plug-ins > MCP Bridge shows the endpoint."
echo "  2. Register it with your MCP client, e.g.:"
echo "       claude mcp add --transport http tunerstudio http://127.0.0.1:8765/mcp"
echo
echo "Settings (port, read-only mode, what is allowed): ~/.efiAnalytics/TunerStudio/mcp-bridge/config.properties"
echo "To remove: delete $PLUGINS/tsmcp-bridge.jar and restart TunerStudio."
