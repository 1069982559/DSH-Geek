"""Exercise the exact Node helper from an APK, not the Android RUN_COMMAND grant."""
import os
import socket
import struct
import subprocess
import sys
import tempfile
import uuid
import zipfile
from pathlib import Path

prefix = '/data/data/com.termux/files/usr'
with zipfile.ZipFile(sys.argv[1]) as apk:
    script = apk.read('assets/termux-pty.js').decode()

for valid in (False, True):
    peer, proof = str(uuid.uuid4()), str(uuid.uuid4())
    with tempfile.TemporaryDirectory() as home, socket.socket() as server:
        server.bind(('127.0.0.1', 0))
        server.listen(1)
        server.settimeout(8)
        p = subprocess.Popen([prefix + '/bin/node', '-e', script, str(server.getsockname()[1]), peer, proof],
                             env=dict(HOME=home, PREFIX=prefix, PATH=prefix+'/bin:/system/bin', TERM='dumb'),
                             stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            conn, _ = server.accept()
            with conn:
                conn.settimeout(8)
                uid = os.getuid()
                assert uid != 0 and conn.recv(36, socket.MSG_WAITALL) == peer.encode()
                conn.sendall((proof if valid else str(uuid.uuid4())).encode())
                if not valid:
                    assert conn.recv(1) == b''
                else:
                    with conn.makefile('rb') as stream:
                        assert stream.read(4) == b'PTY1'
                        conn.sendall(b'R'+struct.pack('>HHH', 4, 83, 27))
                        command = b"printf '\\nCHECK=%s:%s:%s\\n' \"$(id -u)\" \"$(stty size)\" \"$(command -v pkg)\"; exit\n"
                        conn.sendall(b'D'+struct.pack('>H',len(command))+command)
                        output = stream.read(65536).replace(b'\r', b'')
                        assert f'\nCHECK={uid}:27 83:{prefix}/bin/pkg\n'.encode() in output
            assert p.wait(timeout=5) == 0
        finally:
            if p.poll() is None:
                p.kill()
            p.wait()
print('PASS packaged helper: wrong challenge rejected; PTY handshake, uid, resize, input, output, exit')
