"""Real native lifecycle, persistent SRAM and snapshot acceptance."""
import queue
import subprocess
import sys
import threading
import time
from pathlib import Path

host, core, rom, save = sys.argv[1:]
save = Path(save)
state = Path(str(save) + ".state")

class Guest:
    def __init__(self, resume=False):
        args = [host, core, rom, str(save)] + (["--resume"] if resume else [])
        self.proc = subprocess.Popen(args, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        self.colors = queue.Queue(maxsize=8)
        self.events = queue.Queue()
        self.frames = 0
        def frames():
            while True:
                data = self.proc.stdout.read(240*160*4)
                if len(data) != 240*160*4:
                    return
                self.frames += 1
                try:
                    self.colors.put_nowait(data[:4])
                except queue.Full:
                    pass
        def events():
            for raw in self.proc.stderr:
                line = raw.decode(errors="replace").strip()
                print(line, flush=True)
                self.events.put(line)
        self.threads = [threading.Thread(target=f, daemon=True) for f in (frames, events)]
        for t in self.threads:
            t.start()
    def send(self, op, focus=False, mask=0):
        self.proc.stdin.write(bytes([ord(op),int(focus),mask&255,mask>>8]))
        self.proc.stdin.flush()
    def expect_event(self, prefix):
        deadline=time.monotonic()+15
        while time.monotonic()<deadline:
            try:
                if self.events.get(timeout=.2).startswith(prefix):
                    return
            except queue.Empty:
                if self.proc.poll() is not None:
                    break
        raise RuntimeError("missing receipt: "+prefix)
    def expect_color(self, green):
        deadline=time.monotonic()+15
        while time.monotonic()<deadline:
            try:
                b,g,r,a=self.colors.get(timeout=.2)
                if a==255 and b==0 and (g>=248 and r==0 if green else r>=248 and g==0):
                    return
            except queue.Empty:
                if self.proc.poll() is not None:
                    break
        raise RuntimeError("guest color transition missing")
    def stop(self):
        self.send("Q")
        if self.proc.wait(timeout=15)!=0:
            raise RuntimeError("unclean exit")
    def cleanup(self):
        if self.proc.poll() is None:
            self.proc.kill()
            self.proc.wait(timeout=10)
        for t in self.threads:
            t.join(timeout=3)
        for pipe in (self.proc.stdin,self.proc.stdout,self.proc.stderr):
            pipe.close()

g=Guest()
try:
    g.send("I",True)
    g.expect_color(False)
    g.send("P")
    g.expect_event("SESSION_PAUSED")
    time.sleep(.2)
    count=g.frames
    time.sleep(.3)
    assert g.frames==count, "guest frames advanced while paused"
    g.send("R")
    g.expect_event("SESSION_RESUMED")
    g.send("I",True,1<<8)
    g.expect_color(True)
    g.send("I",True)
    g.send("S")
    g.expect_event("CHECKPOINT_COMMITTED")
    assert save.is_file() and save.read_bytes()[0]==0x42
    assert state.is_file() and state.stat().st_size>0
    g.send("T")
    g.expect_event("SESSION_RESTARTED")
    g.expect_color(True)
    g.stop()
finally:
    g.cleanup()
# Explicit fresh boot proves the cartridge's saved byte, independent of snapshot.
g=Guest()
try:
    g.expect_color(True)
    g.stop()
finally:
    g.cleanup()
g=Guest(resume=True)
try:
    g.expect_event("CHECKPOINT_RESTORED")
    g.expect_color(True)
    g.stop()
finally:
    g.cleanup()
print("MGBA_LIFECYCLE_PASS pause=1 resume=1 restart=1 sram=1 fresh_boot=1 snapshot=1 clean_exit=1",flush=True)
