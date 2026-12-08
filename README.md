# tunerstudio-mcp

A TunerStudio plugin that runs an MCP server, so an AI client like Claude can read and change settings, watch
live engine data and record datalogs on a Megasquirt ECU while TunerStudio stays open.

Edits go through TunerStudio's own tune model. They show up in its dialogs, get checked against the ECU
definition and can be undone like any other change.

Not affiliated with EFI Analytics.

## Requirements

- TunerStudio MS 3.3.01, registered edition (Lite has plugins turned off)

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

### Quick Install

If you'd rather not do this yourself, paste the prompt below into an agent that can run commands on your
computer, such as Claude Code. It will ask before installing anything.

```text
Install the tunerstudio-mcp plugin from https://github.com/elliotjarnit/tunerstudio-mcp for me.

1. Find my TunerStudio install: the folder that contains TunerStudioMS.jar. Check that it's TunerStudio MS
   3.3.01 and the registered edition. If it isn't, stop and tell me, because the plugin won't work.
2. Clone the repository and read its README.
3. Install the prebuilt plugin: run ./install.sh on Linux or macOS, or
   powershell -ExecutionPolicy Bypass -File install.ps1 on Windows.
4. If the download fails because there's no release yet, build from source instead. That needs a Java JDK
   17 or newer; if it's missing, tell me which one you'd install and wait for my OK. Then run
   ./install.sh --from-source (with TS_HOME set to the folder from step 1), or on Windows
   install.ps1 -FromSource -TsHome "<folder from step 1>".
5. Tell me to restart TunerStudio, and wait until I say it's done. Then confirm that
   .efiAnalytics/TunerStudio/mcp-bridge/config.properties exists and set readOnly=true in it, so nothing
   can change my tune until I decide otherwise. Tell me to restart TunerStudio once more.
6. Add the server to my MCP client. For Claude Code that's:
   claude mcp add --transport http tunerstudio http://127.0.0.1:8765/mcp
7. Check that you can connect and read my tune, then tell me how to turn off read-only mode when I'm ready.
```

## Manual Install

The install scripts download the prebuilt plugin from the
[latest release](https://github.com/elliotjarnit/tunerstudio-mcp/releases/latest) and copy it into
TunerStudio's plugins folder.

Linux and macOS:

```bash
curl -fsSL https://raw.githubusercontent.com/elliotjarnit/tunerstudio-mcp/main/install.sh | sh
```

Windows (PowerShell):

```powershell
irm https://raw.githubusercontent.com/elliotjarnit/tunerstudio-mcp/main/install.ps1 | iex
```

Or download `tsmcp-bridge.jar` from the release yourself and put it in `.efiAnalytics/TunerStudio/plugins`
in your home folder.

Restart TunerStudio, then add the server to your MCP client (replace with your agent's mcp command):

```bash
claude mcp add --transport http tunerstudio http://127.0.0.1:8765/mcp
```

### Build from source

Needs a JDK 17+. Set `TS_HOME` (or `-TsHome` on Windows) if TunerStudio isn't in the default location.

```bash
git clone https://github.com/elliotjarnit/tunerstudio-mcp.git
cd tunerstudio-mcp
./install.sh --from-source
```

On Windows, from the clone: `powershell -ExecutionPolicy Bypass -File install.ps1 -FromSource`.

Maintainers publish a release with `./release.sh v0.1.0`, which builds the jar and attaches it to a GitHub
release. It's built locally because it compiles against TunerStudio's own jars, which can't go in CI.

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
