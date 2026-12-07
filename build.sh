#!/bin/sh
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
TS_HOME=${TS_HOME:-/usr/lib/tunerstudio}
JDK_BIN=${JDK_BIN:-}

if [ -z "$JDK_BIN" ]; then
	for d in /usr/lib/jvm/java-17-openjdk/bin /usr/lib/jvm/default/bin; do
		if [ -x "$d/javac" ]; then JDK_BIN=$d; break; fi
	done
fi
if [ -z "$JDK_BIN" ]; then
	JDK_BIN=$(dirname "$(command -v javac)") || { echo "No javac found; set JDK_BIN" >&2; exit 1; }
fi
if [ ! -f "$TS_HOME/TunerStudioMS.jar" ]; then
	echo "TunerStudioMS.jar not found in $TS_HOME; set TS_HOME" >&2
	exit 1
fi

OUT="$HERE/bridge/build"
rm -rf "$OUT"
mkdir -p "$OUT/classes"

CP="$TS_HOME/TunerStudioMS.jar:$TS_HOME/lib/TunerStudioPluginAPI.jar:$TS_HOME/lib/gson-2.9.0.jar"
"$JDK_BIN/javac" --release 17 -Xlint:-options -nowarn -cp "$CP" -d "$OUT/classes" "$HERE"/bridge/src/tsmcp/*.java
"$JDK_BIN/jar" --create --file "$OUT/tsmcp-bridge.jar" --manifest "$HERE/bridge/MANIFEST.MF" -C "$OUT/classes" .
echo "Built $OUT/tsmcp-bridge.jar"
