"""Run with python3 local-api-test/termux-upload-wire.py on stock Termux. No model turn."""
import base64
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import socket
import stat
import subprocess
import tempfile
import traceback
from urllib.parse import urlencode
import uuid


PREFIX = Path('/data/data/com.termux/files/usr')
HELPER = Path(__file__).resolve().parents[1] / 'dsh-geek/app/android/app/src/geek/assets/termux-engine.js'
HOST = '127.0.0.1'


def exercise(home, port, token):
    cookie = None

    def request(path, body=None, media='application/json'):
        conn = http.client.HTTPConnection(HOST, port, timeout=15)
        try:
            headers = {'Content-Type': media}
            if cookie:
                headers['Cookie'] = cookie
            conn.request('GET' if body is None else 'POST', path, body, headers)
            res = conn.getresponse()
            data = res.read(65537)
            assert len(data) <= 65536
            return res.status, res.headers, data
        finally:
            conn.close()

    def rpc(method, args):
        rid = str(uuid.uuid4())
        message = dict(type='client-request', rpcId=rid, method=method, payload={'args': args})
        status, _, data = request('/api/' + method, json.dumps(message))
        if method == 'workspace.upload.open':
            assert status == 404
            return None
        assert status == 200
        reply = json.loads(data)
        assert reply['type'] == 'server-response' and reply['rpcId'] == rid
        result = reply['result']
        assert result['ok'] is True
        return result['value']

    assert request('/')[0] == 401
    status, headers, _ = request('/?token=' + token)
    assert status == 303 and headers['Location'] == './'
    cookie = headers['Set-Cookie'].split(';', 1)[0]
    data_root = home / '.local/share/dsh-geek'
    cwd = data_root / 'root/workspace/fixture'
    cwd.mkdir()
    session = rpc('session/create', {'request': {'cwd': str(cwd), 'agentPreset': 'standard'}})['sessionId']
    rows = rpc('session/list', {'_request': {}})['items']
    assert any(r['sessionId'] == session and r['cwd'] == str(cwd) and r['blank'] for r in rows)

    # The Files tab uses top-level Remote RPCs, not gateway endpoints. Probe whether
    # stock HTTP exports the open method too; this is not a Remote tunnel simulation.
    payload = bytes(range(256))
    rpc('workspace.upload.open', {'sessionId': session, 'uploadId': str(uuid.uuid4()),
        'name': 'workspace.bin', 'totalBytes': len(payload)})
    assert not any(cwd.iterdir())
    print('workspace.upload.open on stock gateway: HTTP 404; no workspace file')

    for binary in (True, False):
        name = 'stream.bin' if binary else 'inline.bin'
        content = payload if binary else payload[::-1]
        if binary:
            query = urlencode({'sessionId': session, 'name': name})
            status, _, body = request('/api/session/uploadFileBinary?' + query, content, 'application/octet-stream')
            assert status == 200
            result = json.loads(body)
            assert result['ok'] is True
            value = result['value']
        else:
            value = rpc('fileUploads/upload', {'agentId': session, 'request': {
                'name': name, 'data': base64.b64encode(content).decode('ascii')}})
        digest = hashlib.sha256(content).hexdigest()
        store = data_root / 'engine/attachments/v1'
        stored = store / 'files' / digest[:2] / digest / name
        assert not any(cwd.iterdir())
        assert isinstance(value['receiptId'], str) and value['receiptId']
        assert set(value) == {'receiptId', 'file'}
        assert value['file'] == {'attachmentId': 'sha256:' + digest, 'name': name, 'bytes': len(content)}
        assert stored.resolve().is_relative_to(home) and stored.read_bytes() == content
        obj = store / 'file-objects' / digest[:2] / digest
        assert obj.resolve().is_relative_to(home) and obj.read_bytes() == content
        assert all(stat.S_IMODE(path.lstat().st_mode) == 0o400 for path in (obj, stored))
        print(f'{name}: HTTP 200, receipt with digest/name/size, exact stored bytes, no workspace path')

    # An identical upload must reuse both published names; corruption must not
    # be silently repaired by overwriting an existing immutable object.
    query = urlencode({'sessionId': session, 'name': name})
    target = '/api/session/uploadFileBinary?' + query
    inodes = [p.stat().st_ino for p in (obj, stored)]
    status, _, body = request(target, content, 'application/octet-stream')
    replay = json.loads(body)
    assert status == 200 and replay['ok'] is True and replay['value']['file'] == value['file']
    assert [p.stat().st_ino for p in (obj, stored)] == inodes
    obj.chmod(0o600)
    obj.write_bytes(b'damaged fixture')
    status, _, body = request(target, content, 'application/octet-stream')
    rejected = json.loads(body)
    assert status == 200 and rejected['ok'] is False and 'value' not in rejected
    assert rejected['error']['details']['reason'] == 'ATTACHMENT_CORRUPT'
    assert obj.read_bytes() == b'damaged fixture' and stored.read_bytes() == content
    assert not list(store.rglob('.publish-*')) and not any((store / 'tmp').iterdir())
    print('duplicate preserved both inodes; damaged object rejected without overwrite or temporary residue')

    listing = rpc('workspaceFiles/list', {'workspaceFileScopeId': session, 'path': '.'})
    assert listing['entries'] == [] and not listing['truncated']
    print('workspaceFiles/list: empty, matching filesystem')

    marker = cwd / 'control.txt'
    marker.write_bytes(b'workspace read control')
    args = {'workspaceFileScopeId': session, 'path': marker.name, 'range': {'offset': 1, 'limit': 1}}
    read = rpc('workspaceFiles/read', args)
    assert read['absolutePath'] == str(marker) and read['text'].encode() == marker.read_bytes()
    print('workspaceFiles/read: returned absolute path and bytes match the fixture control')


def main():
    if os.getuid() == 0 or not __debug__:
        raise RuntimeError('requires non-root and assertions')
    with tempfile.TemporaryDirectory(dir=PREFIX.parent, prefix='dsh-upload-') as tmp, socket.socket() as server:
        server.bind((HOST, 0))
        server.listen(1)
        server.settimeout(12)
        peer, proof = str(uuid.uuid4()), str(uuid.uuid4())
        proc = subprocess.Popen([PREFIX / 'bin/node', '-e', HELPER.read_text(), str(server.getsockname()[1]), peer, proof],
                                env={'HOME': tmp, 'TMPDIR': tmp, 'PATH': f'{PREFIX}/bin:/system/bin'}, cwd=tmp,
                                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            conn, _ = server.accept()
            with conn, conn.makefile('rb') as stream:
                conn.settimeout(95)
                assert stream.read(36) == peer.encode()
                conn.sendall(proof.encode())
                m = re.fullmatch(rb'READY ([1-9][0-9]{0,4}) ([A-Za-z0-9_-]{43})\n', stream.readline(100))
                assert m and int(m[1]) <= 65535
                exercise(Path(tmp), int(m[1]), m[2].decode('ascii'))
        finally:
            if proc.poll() is None:
                proc.terminate()
            try:
                assert proc.wait(timeout=10) == 0
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
                raise
    assert not Path(tmp).exists()
    print('PASS: helper exited and temporary HOME removed')


if __name__ == '__main__':
    try:
        main()
    except Exception as exc:
        # Never expose argv, login URLs, cookies, receipts or raw response bodies.
        raise SystemExit(f'FAIL: {type(exc).__name__} at line {traceback.extract_tb(exc.__traceback__)[-1].lineno}') from None
