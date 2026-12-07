#!/bin/sh
set -eu

HERE=$(cd "$(dirname "$0")/.." && pwd)
SANDBOX=${SANDBOX:-$HERE/.sandbox}
TS_HOME=${TS_HOME:-/usr/lib/tunerstudio}
TSMCP_PORT=${TSMCP_PORT:-18765}
SIM_PORT=${SIM_PORT:-29000}
SB_HOME=$SANDBOX/home
PROJECT=$SB_HOME/TunerStudioProjects/Sandbox
export TSMCP_URL="http://127.0.0.1:$TSMCP_PORT/mcp"

setup() {
	src=${1:?usage: $0 setup <project-dir>}
	[ -f "$src/projectCfg/project.properties" ] || { echo "Not a TunerStudio project: $src" >&2; exit 1; }
	rm -rf "$SANDBOX"
	mkdir -p "$SB_HOME/.efiAnalytics/TunerStudio/plugins" "$PROJECT/DataLogs"
	cp "$HOME/.efiAnalytics/tsMS.reg" "$SB_HOME/.efiAnalytics/" 2>/dev/null || echo "warning: no registration file; plugins need a registered edition" >&2
	cp -r "$src/projectCfg" "$src/dashboard" "$PROJECT/"
	cp "$src/CurrentTune.msq" "$PROJECT/"
	newest=$(ls -t "$src"/DataLogs/*.mlg 2>/dev/null | head -1 || true)
	[ -n "$newest" ] && cp "$newest" "$PROJECT/DataLogs/"
	# The simulator does not model scatter runtime reads.
	sed -i 's|<pcVariable name="scatterRuntimeEnabled">"Enabled"</pcVariable>|<pcVariable name="scatterRuntimeEnabled">"Disabled"</pcVariable>|' "$PROJECT/CurrentTune.msq"
	props=$PROJECT/projectCfg/project.properties
	grep -v -e '^CommSetting' -e '^projectName=' -e '^tuneFileDir=' -e '^logFileDir=' -e '^commPort=' "$props" > "$props.new"
	host=$(uname -n)
	for who in MS "$host"; do
		{
			echo "CommSetting${who}CommDriver.controllerInterfaceId=TCP/IP - WiFi driver"
			echo "CommSetting${who}CommDriver.TCP/IP\\ -\\ WiFi\\ driverIP\\ Address=127.0.0.1"
			echo "CommSetting${who}CommDriver.TCP/IP\\ -\\ WiFi\\ driverPort=$SIM_PORT"
		} >> "$props.new"
	done
	{
		echo "projectName=Sandbox"
		echo "tuneFileDir=$PROJECT"
		echo "logFileDir=$PROJECT/DataLogs"
	} >> "$props.new"
	mv "$props.new" "$props"
	cat > "$SB_HOME/.efiAnalytics/tsUser.properties" <<PROPS
automaticUpdates=false
lastProjectPath=$PROJECT
projectsDir=$SB_HOME/TunerStudioProjects
recentlyOpenedProject_0=$PROJECT
version=3.3.01
valid=true
PROPS
	echo "Sandbox created in $SANDBOX"
}

start() {
	[ -d "$PROJECT" ] || { echo "Run '$0 setup' first" >&2; exit 1; }
	cp "$HERE/bridge/build/tsmcp-bridge.jar" "$SB_HOME/.efiAnalytics/TunerStudio/plugins/"
	cd "$TS_HOME"
	setsid xvfb-run -a -s "-screen 0 1600x1000x24" java \
		-Duser.home="$SB_HOME" -Dtsmcp.port="$TSMCP_PORT" -Dtsmcp.debug=true ${TSMCP_OPTS:-} \
		-Djava.library.path=lib -cp ".:lib:plugins" -Dfile.encoding=UTF8 \
		-jar TunerStudioMS.jar -noSplash > "$SANDBOX/tunerstudio.out" 2>&1 &
	echo $! > "$SANDBOX/ts.pid"
	i=0
	until curl -fs "http://127.0.0.1:$TSMCP_PORT/health" > /dev/null 2>&1; do
		i=$((i + 1))
		[ $i -gt 60 ] && { echo "Bridge did not come up; see $SANDBOX/tunerstudio.out" >&2; exit 1; }
		sleep 1
	done
	echo "Sandbox TunerStudio is up; bridge at $TSMCP_URL"
}

sim() {
	python3 "$HERE/test/mcp.py" call debug_dump_pages > "$SANDBOX/pages.json"
	: > "$SANDBOX/sim.jsonl"
	setsid python3 "$HERE/sim/ms3sim.py" --port "$SIM_PORT" --ini "$PROJECT/projectCfg/mainController.ini" \
		--pages "$SANDBOX/pages.json" --log "$SANDBOX/sim.jsonl" > "$SANDBOX/sim.out" 2>&1 &
	echo $! > "$SANDBOX/sim.pid"
	sleep 1
	cat "$SANDBOX/sim.out"
}

stop() {
	for name in ts sim; do
		if [ -f "$SANDBOX/$name.pid" ]; then
			pid=$(cat "$SANDBOX/$name.pid")
			kill -- "-$pid" 2>/dev/null || kill "$pid" 2>/dev/null || true
			rm -f "$SANDBOX/$name.pid"
		fi
	done
	echo "Sandbox stopped"
}

case "${1:-}" in
	setup) shift; setup "$@" ;;
	start) start ;;
	sim) sim ;;
	stop) stop ;;
	*)
		cat >&2 <<USAGE
usage: $0 setup <project-dir>   copy a TunerStudio project into the sandbox
       $0 start                 start the sandbox TunerStudio (bridge on port $TSMCP_PORT)
       $0 sim                   start the ECU simulator, seeded from the sandbox tune
       $0 stop                  stop both
USAGE
		exit 2
		;;
esac
