#!/usr/bin/env python3
# MS3 "newserial" protocol over TCP. Realtime offsets match MS3 firmware 1.6 ("MS3 Format 0592.13 ").
import argparse
import json
import math
import random
import re
import socket
import struct
import threading
import time
import zlib

OUTPC_SIZE = 512
ERR_UNRECOGNISED = 0x83
ERR_OUT_OF_RANGE = 0x84


class Ecu:
    def __init__(self, signature, version, pages, log_path):
        self.signature = signature.encode("latin-1").ljust(20, b"\0")[:20]
        self.version = version.encode("latin-1").ljust(60, b"\0")[:60]
        self.tables = {int(k): bytearray.fromhex(v) for k, v in pages.items()}
        self.started = time.time()
        self.lock = threading.Lock()
        self.log_path = log_path
        self.unburned = set()

    def log(self, event, **fields):
        if not self.log_path:
            return
        fields.update(event=event, t=round(time.time() - self.started, 3))
        with open(self.log_path, "a") as f:
            f.write(json.dumps(fields) + "\n")

    def table(self, table_id):
        if table_id not in self.tables:
            self.tables[table_id] = bytearray(1024)
        return self.tables[table_id]

    def outpc(self):
        t = time.time() - self.started
        b = bytearray(OUTPC_SIZE)
        rpm = 900 + 25 * math.sin(t / 1.7) + random.uniform(-6, 6)
        struct.pack_into(">H", b, 0, int(t) & 0xFFFF)                  # seconds
        struct.pack_into(">H", b, 6, int(rpm))                        # rpm
        struct.pack_into(">h", b, 8, 150)                             # advance, 0.1 deg
        b[11] = 0x01                                                  # engine: running
        struct.pack_into(">h", b, 18, int(380 + 8 * math.sin(t / 2.3)))  # map, 0.1 kPa
        struct.pack_into(">h", b, 20, 950)                            # mat, 0.1 degF
        struct.pack_into(">h", b, 22, 1850)                           # coolant, 0.1 degF
        struct.pack_into(">h", b, 24, 0)                              # tps, 0.1 %
        struct.pack_into(">h", b, 26, 138)                            # battery, 0.1 V
        b[252] = int(147 + 3 * math.sin(t / 0.9))                     # afr1, 0.1 AFR
        return bytes(b)

    def handle(self, payload):
        cmd = payload[:1]
        with self.lock:
            if cmd == b"F":
                return 0x00, b"002"
            if cmd == b"I":
                return 0x00, b"\x00"
            if cmd == b"Q":
                return 0x00, self.signature
            if cmd == b"S":
                return 0x00, self.version
            if cmd == b"c":
                return 0x00, struct.pack(">H", int(time.time() - self.started) & 0xFFFF)
            if cmd == b"f":
                return 0x00, bytes([2]) + struct.pack(">HH", 2048, 2048)
            if cmd == b"A":
                return 0x01, self.outpc()
            if cmd == b"r" and len(payload) >= 7:
                _, table_id, offset, size = struct.unpack(">BBHH", payload[1:7])
                if table_id == 7:
                    return 0x01, self.outpc()[offset:offset + size]
                if table_id == 0x0E:
                    return 0x02, self.version[offset:offset + size]
                if table_id == 0x0F:
                    return 0x02, self.signature[offset:offset + size]
                data = self.table(table_id)
                if offset + size > len(data):
                    return ERR_OUT_OF_RANGE, b""
                return 0x02, bytes(data[offset:offset + size])
            if cmd == b"w" and len(payload) >= 7:
                _, table_id, offset, size = struct.unpack(">BBHH", payload[1:7])
                data = payload[7:7 + size]
                if table_id == 7:
                    self.log("command", offset=offset, data=data.hex())
                    return 0x00, b""
                target = self.table(table_id)
                if offset + len(data) > len(target) or len(data) != size:
                    return ERR_OUT_OF_RANGE, b""
                target[offset:offset + size] = data
                self.unburned.add(table_id)
                self.log("write", table=table_id, offset=offset, data=data.hex())
                return 0x00, b""
            if cmd == b"b" and len(payload) >= 3:
                table_id = payload[2]
                self.unburned.discard(table_id)
                self.log("burn", table=table_id)
                return 0x04, b""
            if cmd == b"k" and len(payload) >= 3:
                table_id = payload[2]
                return 0x00, struct.pack(">I", zlib.crc32(bytes(self.table(table_id))) & 0xFFFFFFFF)
        self.log("unrecognised", payload=payload.hex())
        return ERR_UNRECOGNISED, b""


def serve_client(conn, ecu):
    buf = b""
    conn.settimeout(None)
    try:
        while True:
            chunk = conn.recv(4096)
            if not chunk:
                return
            buf += chunk
            while buf:
                if buf[0] >= 0x41:
                    cmd, buf = buf[:1], buf[1:]
                    _, reply = ecu.handle(cmd)
                    conn.sendall(reply)
                    continue
                if len(buf) < 2:
                    break
                size = struct.unpack(">H", buf[:2])[0]
                if len(buf) < 2 + size + 4:
                    break
                payload, crc = buf[2:2 + size], struct.unpack(">I", buf[2 + size:6 + size])[0]
                buf = buf[6 + size:]
                if zlib.crc32(payload) & 0xFFFFFFFF != crc:
                    flag, reply = 0x82, b""
                else:
                    flag, reply = ecu.handle(payload)
                body = bytes([flag]) + reply
                conn.sendall(struct.pack(">H", len(body)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF))
    except OSError:
        return
    finally:
        conn.close()


def page_tables(ini_path):
    text = open(ini_path, "rb").read().decode("latin-1")
    line = re.search(r"^\s*pageIdentifier\s*=\s*(.+)$", text, re.M).group(1)
    ids = [int(x, 16) for x in re.findall(r"\\x([0-9a-fA-F]{2})\"", line)]
    sig = re.search(r"^\s*signature\s*=\s*\"([^\"]*)\"", text, re.M).group(1)
    return ids, sig


def main():
    ap = argparse.ArgumentParser(description="Megasquirt-3 protocol simulator for testing the bridge without an ECU.")
    ap.add_argument("--port", type=int, default=29000)
    ap.add_argument("--ini", required=True, help="ECU definition the project uses")
    ap.add_argument("--pages", help="JSON {page number: hex} as dumped by the bridge's debug_dump_pages tool")
    ap.add_argument("--log", help="append writes, burns and commands to this JSONL file")
    args = ap.parse_args()

    ids, sig = page_tables(args.ini)
    pages = {}
    if args.pages:
        for page, hexdata in json.load(open(args.pages)).items():
            pages[ids[int(page) - 1]] = hexdata
    ecu = Ecu(sig, "MS3 simulator (tunerstudio-mcp test double)", pages, args.log)

    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("127.0.0.1", args.port))
    srv.listen(2)
    print(f"ms3sim listening on 127.0.0.1:{args.port}, {len(pages)} pages seeded", flush=True)
    while True:
        conn, _ = srv.accept()
        threading.Thread(target=serve_client, args=(conn, ecu), daemon=True).start()


if __name__ == "__main__":
    main()
