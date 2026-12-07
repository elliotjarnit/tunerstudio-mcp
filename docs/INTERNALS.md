# TunerStudio internals the bridge relies on

TunerStudio's public plugin API (`lib/TunerStudioPluginAPI.jar`, `com.efiAnalytics.plugin.*`) covers reading
and writing settings, subscribing to live channels, burning, and going online or offline. It does not expose
help text, enable conditions, menus, tune files, data logging, controller commands or raw commands. For those
the bridge calls TunerStudio's own classes, which a plugin can reach because the plugin class loader is a
child of TunerStudio's.

Those classes are obfuscated. **Every name below is from TunerStudio MS 3.3.01 and will be different in any
other build.** All calls into them are in `bridge/src/tsmcp/Ts.java`; the other files only hold the model
objects it returns (`G.R`, `G.aM`, `G.aH`, `G.bv`, `G.be`, `G.bm`). `Ts.SUPPORTED_VERSION` is compared with
`r.a.a` at startup and the tools are not registered on a mismatch.

## How plugins load (`bl.l`)

- `aP.hO.d()` starts the plugin server at startup when the edition has feature flag `09jtrkgds;okfds`
  (registered MS and above; not Lite).
- Every `*.jar` in `~/.efiAnalytics/TunerStudio/plugins/` is opened, the manifest's `ApplicationPlugin`
  class is loaded with a `URLClassLoader` whose parent is TunerStudio's loader, and it is instantiated
  immediately. The bridge starts its server from that constructor.
- The class is instantiated again each time its menu entry is opened, so startup is guarded by a system
  property.

## Class map

| Class | What it is | Used for |
|---|---|---|
| `r.a` | App constants | `a` = version string, `b`/`c` = product and edition |
| `r.i` | Edition feature flags | `a().a(flag)` |
| `r.j` | Paths | `b(project)` = restore point folder |
| `G.T` | Configuration manager | `a().c()` = working ECU configuration, `d()` = names |
| `G.R` | One ECU configuration | Lookups for everything below; `I()` burn, `ah()` flush, `R()` online, `C()` comm manager, `O()` protocol definition, `e()` UI model, `p()` page image, `w(name)` help text |
| `G.aM` | A setting (INI constant) | `i()` class, `j/f/d/i(Y)` read, `a(Y, …)` write, `r()/s()` limits, `a(row)/b(row)` per-row limits, `v()` digits, `y()` options, `H()` read-only, `E()` power cycle |
| `G.Y` | Page image (the tune's bytes) | `c()` undo, `d()` redo, `a()` clone, `b(page)` raw bytes |
| `G.aH` | Output channel | `o()` last value, `e()` units, `k()` formula |
| `G.cu` | Channel dispatcher | `a(cfg, channel, listener)` subscribe, `a(listener)` unsubscribe |
| `G.i` | Expression evaluator | `a(expr, cfg)` |
| `bH.p` | Condition evaluator | `a(expr, cfg)` for enable and visible conditions |
| `G.bE` | UI model | `b()` menus, `c(name)` panel, `d()` all panels |
| `G.aA` | Menu item | `e()` label, `d()` target, `i()` visible, `aJ()` enable |
| `G.bv` | Dialog or panel | `F()` fields, `K()` child panels, `M()` title |
| `G.bq`, `G.bl` | Dialog field, command button | `b()` setting, `l()` label; `a()` command name |
| `G.be`, `G.bm` | Table, curve | Read through `bl.q.a()` and `bl.g.a()`, TunerStudio's own plugin-API adapters |
| `G.bM` | UI helpers | `i(cfg, name)` is the setting editable now, `b(cfg, name)` menu path |
| `G.z` | Tune diff | `a(cfg, imageA, imageB)` = settings that differ |
| `G.F`, `G.m`, `G.J` | Protocol definition, instruction, comm manager | `F.d()` command names; `m.b(F, name)` command instruction; `m.a(F, int[])` raw write; `J.b(m)` queue; `J.x()` writes queued; `J.C()` unburned |
| `W.aa` | MSQ reader and writer | `a(cfg, path)` load, `a(cfg, path, W.A)` save |
| `aP.f` | App controller | `o()`/`g(path)` start log, `q()` stop, `p()` mark, `d(cfg, note)` restore point, `a(cfg, true)` save current tune, `a(window, dir)` open project |
| `ac.h` | Active data logger | `k()` instance, `u()` logging, `n()` file |
| `aE.a` | Project | `A()` current, `t()` folder, `q()` log folder, `u()` name |

## Behaviour worth knowing

- **Writes.** `aM.a(Y, value)` validates first (throws `V.j` for range, `V.g` otherwise), then changes the
  page image. A listener queues the changed bytes for the controller when online; a background thread sends
  them every 70–250 ms, merging adjacent ranges. Offline, only the image changes.
- **Burn.** `R.I()` waits for queued writes and burns the last written page. TunerStudio burns the previous
  page itself whenever writes move to a different page.
- **Undo.** Edits less than 21 ms apart are one undo step. The bridge spaces its edits so one tool call is
  one step.
- **Live data.** MS3 firmware can send only the runtime bytes TunerStudio asks for ("scatter" reads), so a
  channel is only fresh while something is subscribed to it. `ChannelHub` subscribes the way a gauge does.
- **Reconnecting with offline edits.** TunerStudio compares page CRCs, and on a mismatch shows its modal
  Difference Report. The bridge reports open dialogs in `get_status` and can press their buttons.
- **Option text.** Options of `bits` settings are stored wrapped in double quotes; `Ts` strips them on the
  way out and matches bare text on the way in.
- **Threads.** Setting writes and undo run on the Swing event thread (`Ts.edt`). Burn, tune load and
  logging run off it, as they block.

## Re-targeting another TunerStudio version

1. Decompile the new `TunerStudioMS.jar` (IntelliJ's bundled Fernflower works:
   `java -cp java-decompiler.jar org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler -dgs=1 -rsy=1 TunerStudioMS.jar out/`).
2. Start from `bl/c.java`, `bl/a.java` and `bl/e.java`: they implement the public plugin API on top of the
   internals, so they show the new names for the configuration, setting, channel and UI model classes.
3. Update `Ts.java` and `SUPPORTED_VERSION`, then run `test/smoke.py` in the sandbox.

Stable anchors for finding things again are log strings ("Tune opened,", "Restore point saved",
"Queued Write instructions") and the INI keywords the parser matches.
