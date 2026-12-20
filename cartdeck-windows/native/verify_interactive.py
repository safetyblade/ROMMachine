"""Exercise the real host IPC path against generated GBA homebrew."""
import queue
import subprocess
import sys
import threading
import time

host, core, rom, save = sys.argv[1:]
frame_bytes = 240 * 160 * 4
frames = queue.Queue(maxsize=8)
proc = subprocess.Popen([host, core, rom, save], stdin=subprocess.PIPE, stdout=subprocess.PIPE)

def reader():
    while True:
        frame = proc.stdout.read(frame_bytes)
        if len(frame) != frame_bytes:
            return
        # BGRA on little-endian Windows. Retain only the first pixel.
        try:
            frames.put_nowait(frame[:4])
        except queue.Full:
            pass

def send(focused, mask):
    proc.stdin.write(bytes([ord("I"), int(focused), mask & 255, mask >> 8]))
    proc.stdin.flush()

def expect(label, green):
    deadline = time.monotonic() + 15
    consecutive = 0
    last = None
    while time.monotonic() < deadline:
        if proc.poll() is not None:
            raise RuntimeError(f"host exited during {label}: {proc.returncode}")
        try:
            last = frames.get(timeout=0.2)
        except queue.Empty:
            continue
        b, g, r, a = last
        match = a == 255 and b == 0 and (g >= 248 and r == 0 if green else r >= 248 and g == 0)
        consecutive = consecutive + 1 if match else 0
        if consecutive >= 4:
            print(f"MGBA_IPC_PHASE {label} rgb={r:02x}{g:02x}{b:02x}", flush=True)
            return
    raise RuntimeError(f"frame transition timed out: {label}, last BGRA={last!r}")

thread = threading.Thread(target=reader, daemon=True)
thread.start()
try:
    send(True, 0)
    expect("initial_red", False)
    send(True, 1 << 8)  # RETRO_DEVICE_ID_JOYPAD_A
    expect("pressed_green", True)
    send(True, 0)
    expect("released_red", False)
    send(True, 1 << 8)
    expect("repressed_green", True)
    send(False, 1 << 8)  # simulate focus loss while A remains held
    expect("focus_release_red", False)
    proc.stdin.write(b"Q\0\0\0")
    proc.stdin.flush()
    if proc.wait(timeout=15):
        raise RuntimeError(f"host shutdown failed: {proc.returncode}")
    print("MGBA_IPC_PASS press=1 release=1 focus_release=1 clean_exit=1", flush=True)
finally:
    if proc.poll() is None:
        proc.kill()
        proc.wait(timeout=10)
    proc.stdin.close()
    thread.join(timeout=5)
    proc.stdout.close()
