# tunerstudio-mcp

A TunerStudio plugin that runs an MCP server, so an AI client like Claude can read and change settings, watch
live engine data and record datalogs on a Megasquirt ECU while TunerStudio stays open.

Edits go through TunerStudio's own tune model. They show up in its dialogs, get checked against the ECU
definition and can be undone like any other change.

Not affiliated with EFI Analytics.

## Requirements

- TunerStudio MS 3.3.01, registered edition (Lite has plugins turned off)
- JDK 17+ to build

The plugin uses TunerStudio internals that change between releases. On other versions it loads but only
reports that the version isn't supported. [docs/INTERNALS.md](docs/INTERNALS.md) covers porting it.

## Safety

This changes a running engine. Start with `readOnly=true` and stay with the car.

- Out-of-range values are refused, and table edits are checked before any cell is written
- Nothing is permanent until you `burn`
- A restore point is saved before the first write of each session, and every change is logged to
  `~/.efiAnalytics/TunerStudio/mcp-bridge/audit.jsonl`
- Controller commands, tune loads and dialog clicks need `confirm: true`
- The server only listens on localhost. Set `token` if you want auth on top of that

## Install

```bash
git clone https://github.com/elliotjarnit/tunerstudio-mcp.git
cd tunerstudio-mcp
./build.sh && ./install.sh
```

Set `TS_HOME` if TunerStudio isn't in `/usr/lib/tunerstudio`. Restart TunerStudio, then add the server to
your MCP client:

```bash
claude mcp add --transport http tunerstudio http://127.0.0.1:8765/mcp
```

## Settings

`~/.efiAnalytics/TunerStudio/mcp-bridge/config.properties`, created on first run.

| Key | Default | Effect |
|---|---|---|
| `port` | `8765` | Server port |
| `token` | empty | Require `Authorization: Bearer <token>` |
| `readOnly` | `false` | Block every write |
| `allowControllerCommands` | `true` | Test modes, injector and coil tests |
| `allowTuneLoad` | `true` | Loading a whole `.msq` |
| `allowRawCommands` | `false` | Raw command bytes to the controller |

## Tools

Settings, tables and curves (read, write, undo, burn), live channels, datalogs (`.mlg`), tune files and
restore points, controller commands, and TunerStudio's own prompts.

Not supported yet: high-speed loggers, sensor calibration tables, VE Analyze Live and `.msl` logs.

## Testing without an ECU

`sim/ms3sim.py` is a small Megasquirt-3 simulator. `test/sandbox.sh` runs a second, headless TunerStudio
against it, so you can test while your real one is connected to the car. Needs `Xvfb` and `python3`.

```bash
export TSMCP_URL=http://127.0.0.1:18765/mcp
test/sandbox.sh setup ~/TunerStudioProjects/MyCar
test/sandbox.sh start
test/mcp.py call open_project '{"path": "'$PWD'/.sandbox/home/TunerStudioProjects/Sandbox"}'
test/sandbox.sh sim
test/mcp.py call go_online
test/smoke.py
test/sandbox.sh stop
```

## License

[MIT](LICENSE)
