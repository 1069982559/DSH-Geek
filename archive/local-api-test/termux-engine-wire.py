"""Native Termux smoke test. Never print a response, command line, or exception containing wire data."""
import http.client
import json
import os
from pathlib import Path
import re
import signal
import socket
import subprocess
import tempfile
import time
import uuid


PREFIX = '/data/data/com.termux/files/usr'
HOST = '127.0.0.1'
SCRIPT = (Path(__file__).resolve().parents[1] / 'dsh-geek/app/android/app/src/geek/assets/termux-engine.js').read_text()


def request(port, path, body=None, cookie=None):
    # http.client uses neither proxy settings nor redirects. Authority is never parsed from wire data.
    conn = http.client.HTTPConnection(HOST, port, timeout=10)
    try:
        headers = {'Content-Type': 'application/json'}
        if cookie:
            headers['Cookie'] = cookie
        conn.request('GET' if body is None else 'POST', path, body, headers)
        res = conn.getresponse()
        return res.status, res.headers, res.read()
    finally:
        conn.close()


def test(mode):
    assert os.getuid() != 0
    with tempfile.TemporaryDirectory(prefix='dsh-engine-', dir=PREFIX + '/tmp') as home, socket.socket() as server:
        server.bind((HOST, 0))
        server.listen(1)
        server.settimeout(10)
        peer, proof = str(uuid.uuid4()), str(uuid.uuid4())
        args = [PREFIX + '/bin/node', '-e', SCRIPT, str(server.getsockname()[1]), peer, proof]
        proc = subprocess.Popen(args, env={'HOME': home, 'TMPDIR': home, 'PATH': PREFIX + '/bin:/system/bin'},
                                stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        try:
            conn, _ = server.accept()
            with conn, conn.makefile('rb') as stream:
                conn.settimeout(95)
                assert stream.read(36) == peer.encode()
                if mode in ('wrong', 'extra'):
                    conn.sendall(peer.encode() if mode == 'wrong' else proof.encode() + b'!')
                    assert not stream.read(1)
                    assert not (Path(home) / '.local').exists()
                else:
                    conn.sendall(proof[:10].encode())
                    time.sleep(0.1)
                    assert not (Path(home) / '.local').exists()
                    conn.sendall(proof[10:].encode())
                    m = re.fullmatch(rb'READY ([1-9][0-9]{0,4}) ([A-Za-z0-9_-]{43})\n', stream.readline(100))
                    assert m
                    port = int(m[1])
                    assert 0 < port <= 65535
                    assert (Path(home) / '.local/share/dsh-geek/engine/profiles/web').is_dir()
                    # Select by this fixture's parent PID, never by executable name.
                    children = subprocess.check_output([PREFIX + '/bin/pgrep', '-P', str(proc.pid)])
                    pid, = map(int, children.split())
                    child = Path(f'/proc/{pid}')
                    assert os.getpgid(pid) == os.getsid(pid) == pid
                    assert os.readlink(child / 'fd/0').startswith('/dev/pts/')
                    assert os.readlink(child / 'cwd') == home + '/.local/share/dsh-geek/root/workspace'
                    assert child.stat().st_uid == os.getuid()
                    if mode == 'disconnect':
                        assert request(port, '/')[0] == 401
                        status, headers, _ = request(port, '/?token=' + m[2].decode())
                        assert status == 303 and headers['Location'] == './'
                        cookie = headers['Set-Cookie'].split(';')[0]
                        rpc_id = str(uuid.uuid4())
                        body = json.dumps({'type': 'client-request', 'method': 'session/list', 'rpcId': rpc_id,
                                           'payload': {'args': {'_request': {}}}})
                        status, _, data = request(port, '/api/session/list', body, cookie)
                        assert status == 200
                        reply = json.loads(data)
                        assert reply['rpcId'] == rpc_id and reply['result']['ok'] is True
                        conn.shutdown(socket.SHUT_WR)
                    elif mode == 'term':
                        proc.terminate()
                    elif mode == 'stopped':
                        os.kill(pid, signal.SIGSTOP)
                        conn.shutdown(socket.SHUT_WR)
                    else:
                        proc.kill()
                    assert not stream.read(1)
                    deadline = time.monotonic() + 10
                    while child.exists():
                        # A killed orphan can briefly await reaping by Android init.
                        try:
                            if (child / 'stat').read_text().rsplit(')', 1)[1].split()[0] == 'Z':
                                break
                        except FileNotFoundError:
                            break
                        assert time.monotonic() < deadline
                        time.sleep(0.05)
                    while True:
                        try:
                            socket.create_connection((HOST, port), timeout=1).close()
                        except ConnectionRefusedError:
                            break
                        assert time.monotonic() < deadline
                        time.sleep(0.05)
            assert proc.wait(timeout=10) == (-9 if mode == 'kill' else 0)
            assert not any(proc.communicate())
        finally:
            if proc.poll() is None:
                proc.terminate()
                try:
                    proc.wait(timeout=8)
                except subprocess.TimeoutExpired:
                    proc.kill()
                    proc.wait()


if __name__ == '__main__':
    for case in ('wrong', 'extra', 'disconnect', 'term', 'stopped', 'kill'):
        try:
            test(case)
        except Exception as exc:
            import traceback
            raise SystemExit(f'FAIL {case}: {type(exc).__name__} at line {traceback.extract_tb(exc.__traceback__)[-1].lineno}') from None
        print('PASS', case, flush=True)
