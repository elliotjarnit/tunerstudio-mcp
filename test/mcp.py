#!/usr/bin/env python3
import json
import os
import sys
import urllib.request

URL = os.environ.get("TSMCP_URL", "http://127.0.0.1:8765/mcp")


def rpc(method, params=None, rid=1):
    body = json.dumps({"jsonrpc": "2.0", "id": rid, "method": method, "params": params or {}}).encode()
    req = urllib.request.Request(URL, data=body, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=120) as resp:
        return json.loads(resp.read())


def call(name, args=None):
    result = rpc("tools/call", {"name": name, "arguments": args or {}})["result"]
    text = result["content"][0]["text"]
    if result.get("isError"):
        return True, text
    return False, json.loads(text)


def main():
    if len(sys.argv) < 2 or sys.argv[1] not in ("list", "call", "init"):
        print("usage: mcp.py list | init | call <tool> ['<json args>']   (TSMCP_URL overrides the endpoint)")
        return 2
    if sys.argv[1] == "init":
        print(json.dumps(rpc("initialize", {"protocolVersion": "2025-06-18", "capabilities": {},
                                            "clientInfo": {"name": "mcp.py", "version": "0"}}), indent=1))
        return 0
    if sys.argv[1] == "list":
        for tool in rpc("tools/list")["result"]["tools"]:
            print(f"{tool['name']:28s} {tool['description'][:90]}")
        return 0
    args = json.loads(sys.argv[3]) if len(sys.argv) > 3 else {}
    is_error, out = call(sys.argv[2], args)
    print(out if is_error else json.dumps(out, indent=1))
    return 1 if is_error else 0


if __name__ == "__main__":
    sys.exit(main())
