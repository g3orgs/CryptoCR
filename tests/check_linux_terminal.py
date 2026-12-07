"""Start the packaged CryptoQR in a real pseudo-terminal and exit via Escape."""

import errno
import fcntl
import os
import pty
import select
import signal
import struct
import sys
import tempfile
import termios
import time
from pathlib import Path


def smoke_test(appimage):
    with tempfile.TemporaryDirectory() as config:
        pid, terminal = pty.fork()
        if pid == 0:
            try:
                fcntl.ioctl(0, termios.TIOCSWINSZ, struct.pack("HHHH", 30, 100, 0, 0))
                env = os.environ | {
                    "TERM": "xterm-256color",
                    "LC_ALL": "C.UTF-8",
                    "XDG_CONFIG_HOME": config,
                    "APPIMAGE_EXTRACT_AND_RUN": "1",
                }
                env.pop("DISPLAY", None)
                env.pop("WAYLAND_DISPLAY", None)
                os.execve(appimage, [appimage], env)
            finally:
                os._exit(127)

        deadline = time.monotonic() + 40
        screen = bytearray()
        sent_quit = False
        reaped = False
        try:
            while time.monotonic() < deadline:
                if select.select([terminal], [], [], 0.1)[0]:
                    try:
                        screen.extend(os.read(terminal, 8192))
                    except OSError as error:
                        if error.errno != errno.EIO:
                            raise
                # The last line of the Big wordmark is distinct from the ordinary window title.
                if not sent_quit and b"|___/|_|" in screen and (
                    b"Verschl" in screen or b"Encrypt" in screen
                ):
                    os.write(terminal, b"\x1b")
                    sent_quit = True

                exited, status = os.waitpid(pid, os.WNOHANG)
                if exited:
                    reaped = True
                    if sent_quit and os.waitstatus_to_exitcode(status) == 0:
                        print("CryptoQR opened its terminal home screen and quit cleanly.")
                        return
                    break
            raise SystemExit(f"CryptoQR terminal startup failed. Output: {bytes(screen[-4000:])!r}")
        finally:
            os.close(terminal)
            if not reaped:
                try:
                    os.killpg(pid, signal.SIGKILL)
                except ProcessLookupError:
                    pass
                os.waitpid(pid, 0)


if __name__ == "__main__":
    smoke_test(str(Path(sys.argv[1]).resolve(strict=True)))
