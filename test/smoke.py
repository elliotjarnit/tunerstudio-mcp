#!/usr/bin/env python3
# Writes, burns and sends controller commands. Only run against the sandbox simulator.
import json
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import mcp  # noqa: E402

SIM_LOG = os.environ.get("SIM_LOG", os.path.join(os.path.dirname(__file__), "..", ".sandbox", "sim.jsonl"))
failures = []


def sim_events():
    with open(SIM_LOG) as f:
        return [json.loads(line) for line in f]


def ok(name, args=None):
    is_error, out = mcp.call(name, args)
    if is_error:
        raise AssertionError(f"{name} failed: {out}")
    return out


def refused(name, args=None):
    is_error, out = mcp.call(name, args)
    if not is_error:
        raise AssertionError(f"{name} should have been refused but returned {out}")
    return out


def check(label, fn):
    try:
        fn()
        print(f"ok    {label}")
    except Exception as e:
        failures.append(label)
        print(f"FAIL  {label}: {e}")


def status_and_project():
    st = ok("get_status")
    firmware = st["ecu"].get("firmware", "")
    assert "simulator" in firmware, f"refusing to run: ECU is not the simulator ({firmware!r})"
    assert st["ecu"]["online"] is True


def reads():
    hit = ok("search_settings", {"query": "reqFuel"})["settings"][0]
    assert hit["name"] == "reqFuel"
    detail = ok("get_settings", {"names": ["reqFuel", "nCylinders"]})["settings"]
    assert detail[0]["units"] == "ms" and "max" in detail[0]
    assert "INVALID" not in detail[1]["options"] and detail[1]["value"] in detail[1]["options"]
    table = ok("get_table", {"name": "veTable1Tbl"})
    assert len(table["rows"]) == 16 and len(table["rows"][0]["cells"]) == 16
    assert table["x"]["channel"] == "rpm" and len(table["x"]["bins"]) == 16
    assert ok("list_menus")["menus"], "no menus"
    assert ok("get_dialog", {"name": "combinedidle", "depth": 3})["panels"]
    assert ok("list_curves")["curves"] and ok("list_tables")["tables"]
    refused("get_settings", {"names": ["noSuchSetting"]})


def live():
    values = ok("read_channels", {"names": ["rpm", "map", "coolant"]})["values"]
    assert 700 < values["rpm"] < 1100, values
    assert 30 < values["map"] < 45, values
    sample = ok("sample_channels", {"names": ["rpm"], "duration_s": 1})["channels"]["rpm"]
    assert sample["min"] <= sample["mean"] <= sample["max"]


def scalar_write_burn_undo():
    before = ok("get_settings", {"names": ["reqFuel"]})["settings"][0]["value"]
    target = round(before + 0.2, 2)
    n = len(sim_events())
    res = ok("set_setting", {"name": "reqFuel", "value": target})
    assert res["old"] == before and res["new"] == target and res["online"] is True
    time.sleep(1)
    writes = [e for e in sim_events()[n:] if e["event"] == "write"]
    assert writes and writes[-1]["data"] == f"{round(target * 1000):04x}", writes
    assert ok("get_status")["ecu"]["unburned_changes"] is True
    n = len(sim_events())
    ok("burn")
    time.sleep(0.5)
    assert any(e["event"] == "burn" for e in sim_events()[n:])
    undone = ok("undo")
    assert undone["reverted_settings"] == ["reqFuel"] and undone["values_now"]["reqFuel"] == before
    time.sleep(1)
    ok("burn")


def validation():
    assert "out of bounds" in refused("set_setting", {"name": "reqFuel", "value": 500}).lower()
    assert "not an option" in refused("set_setting", {"name": "IdleCtl_alg", "value": "bogus"})
    assert "outside" in refused("set_table", {"name": "veTable1Tbl", "cells": [{"row": 0, "col": 0, "value": 9999}]})
    assert "outside" in refused("set_table", {"name": "veTable1Tbl", "cells": [{"row": 16, "col": 0, "value": 50}]})


def table_write_undo():
    before = ok("get_table", {"name": "veTable1Tbl"})["rows"][3]["cells"][2]
    res = ok("set_table", {"name": "veTable1Tbl", "cells": [{"row": 3, "col": 2, "value": 2}], "mode": "add"})
    assert res["cells_changed"] == 1 and res["changes"][0]["new"] == round(before + 2, 1)
    assert ok("undo")["reverted_settings"] == ["veTable1"]
    assert ok("get_table", {"name": "veTable1Tbl"})["rows"][3]["cells"][2] == before
    time.sleep(1)
    ok("burn")


def commands():
    refused("send_controller_command", {"name": "cmdfpon"})
    n = len(sim_events())
    ok("send_controller_command", {"name": "cmdfpon", "confirm": True})
    time.sleep(0.5)
    assert any(e["event"] == "command" for e in sim_events()[n:])


def datalog():
    name = f"smoke-{int(time.time())}"
    started = ok("start_datalog", {"name": name})
    assert started["logging"] is True
    time.sleep(1.5)
    ok("mark_datalog", {"comment": "smoke"})
    time.sleep(1)
    ok("stop_datalog")
    time.sleep(0.5)
    log = ok("read_datalog", {"path": name + ".mlg", "channels": ["RPM"], "max_rows": 5})
    assert log["records_in_range"] > 5 and 700 < log["statistics"]["RPM"]["mean"] < 1100
    assert log["markers"] and "smoke" in log["markers"][0]["text"]


def tune_files():
    name = f"smoke-{int(time.time())}.msq"
    ok("save_tune", {"path": name})
    refused("save_tune", {"path": name})
    assert ok("compare_tune", {"path": name})["differences"] == 0
    before = ok("get_settings", {"names": ["reqFuel"]})["settings"][0]["value"]
    ok("set_setting", {"name": "reqFuel", "value": round(before + 0.3, 2)})
    diff = ok("compare_tune", {"path": name})
    assert [s["name"] for s in diff["settings"]] == ["reqFuel"]
    refused("load_tune", {"path": name})
    assert ok("load_tune", {"path": name, "confirm": True})["burned"] is True
    assert ok("get_settings", {"names": ["reqFuel"]})["settings"][0]["value"] == before


def main():
    check("status: online against the simulator", status_and_project)
    if failures:
        print("\nStopping: the remaining checks write to the ECU and must only run against the simulator.")
        return 1
    check("reads: search, settings, table, menus, dialog", reads)
    check("live data: read and sample channels", live)
    check("scalar write reaches the ECU, burn, undo", scalar_write_burn_undo)
    check("out-of-range and invalid values are refused", validation)
    check("table write and undo", table_write_undo)
    check("controller command needs confirm and reaches the ECU", commands)
    check("datalog: start, mark, stop, read", datalog)
    check("tune files: save, compare, load", tune_files)
    print(f"\n{'ALL PASSED' if not failures else str(len(failures)) + ' FAILED'}")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
