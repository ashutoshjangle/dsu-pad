#!/usr/bin/env python3
"""Shows what a DSU server sends, to check the phone without a game: python3 dsu_client.py <phone IP> [port] [seconds]"""
import socket, struct, sys, time, zlib

NAMES = ["Minus", "LS", "RS", "Plus", "Up", "Right", "Down", "Left", "ZL", "ZR", "L", "R", "X", "A", "B", "Y"]


def request(kind, payload=b""):
    packet = bytearray(struct.pack("<4sHHIII", b"DSUC", 1001, 4 + len(payload), 0, 1, kind) + payload)
    struct.pack_into("<I", packet, 8, zlib.crc32(packet))
    return bytes(packet)


def valid(p):
    if len(p) < 20 or p[:4] != b"DSUS" or struct.unpack_from("<H", p, 6)[0] + 16 != len(p):
        return False
    return zlib.crc32(p[:8] + bytes(4) + p[12:]) == struct.unpack_from("<I", p, 8)[0]


def main():
    host = sys.argv[1]
    port = int(sys.argv[2]) if len(sys.argv) > 2 else 26760
    seconds = float(sys.argv[3]) if len(sys.argv) > 3 else 1e9
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.connect((host, port))
    s.settimeout(0.5)
    s.send(request(0x100001, struct.pack("<i4B", 4, 0, 1, 2, 3)))
    start, asked, shown, count, bad, last = time.time(), 0, 0, 0, 0, None
    while time.time() - start < seconds:
        now = time.time()
        if now - asked > 1:
            s.send(request(0x100002, bytes(8)))
            asked = now
        try:
            p = s.recv(1024)
        except (socket.timeout, ConnectionRefusedError):
            print("No answer. Is the app open, and are both on the same network?")
            time.sleep(0.5)
            continue
        if not valid(p):
            bad += 1
            continue
        kind = struct.unpack_from("<I", p, 16)[0]
        if kind == 0x100001:
            print(f"slot {p[20]}: {'connected' if p[21] == 2 else 'empty'}")
        elif kind == 0x100002 and len(p) == 100:
            count += 1
            bits = p[36] | p[37] << 8
            names = [n for i, n in enumerate(NAMES) if bits >> i & 1] + ["Home"] * p[38] + ["Capture"] * p[39]
            stamp = struct.unpack_from("<Q", p, 68)[0]
            if last is not None and stamp < last:
                bad += 1
            last = stamp
            state = (names, tuple(p[40:44]))
            if state != shown or count % 100 == 0:
                shown = state
                m = struct.unpack_from("<6f", p, 76)
                print(f"{' '.join(names) or '-':<16} sticks {tuple(p[40:44])}  acc {m[0]:+.2f} {m[1]:+.2f} {m[2]:+.2f} g"
                      f"  gyro {m[3]:+.0f} {m[4]:+.0f} {m[5]:+.0f} deg/s", flush=True)
    print(f"{count / (time.time() - start):.0f} packets a second, {bad} bad")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
