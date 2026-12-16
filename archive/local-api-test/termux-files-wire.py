"""Exercise the fixed node -e asset with a disposable HOME and no Android service."""
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile
import unittest
import uuid


ASSET = Path(__file__).resolve().parents[1] / 'dsh-geek/app/android/app/src/geek/assets/termux-files.js'


class Listings(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.home = Path(self.tmp.name)
        self.root = self.home / '.local/share/dsh-geek/root/workspace'
        self.root.mkdir(parents=True)

    def exchange(self, parts, mode='normal'):
        with socket.socket() as server:
            server.bind(('127.0.0.1', 0))
            server.listen(1)
            server.settimeout(5)
            peer, proof = (str(uuid.uuid4()).encode() for _ in range(2))
            with subprocess.Popen([shutil.which('node'), '-e', ASSET.read_text(), str(server.getsockname()[1]), peer, proof],
                                  cwd=self.home, env={'HOME': str(self.home), 'PATH': os.environ['PATH']},
                                  stdout=subprocess.PIPE, stderr=subprocess.PIPE, stdin=subprocess.DEVNULL) as proc:
                try:
                    conn, _ = server.accept()
                    with conn:
                        conn.settimeout(5)
                        self.assertTrue(conn.recv(36, socket.MSG_WAITALL) == peer)
                        if mode == 'disconnect':
                            result = b''
                        else:
                            token = peer if mode == 'wrong' else proof
                            conn.sendall(token[:10])
                            conn.sendall(token[10:] + json.dumps(parts, ensure_ascii=False).encode())
                            conn.shutdown(socket.SHUT_WR)
                            with conn.makefile('rb') as stream:
                                result = stream.read(65537)
                    try:
                        output = proc.communicate(timeout=6)
                    except subprocess.TimeoutExpired:
                        raise AssertionError('helper did not exit') from None  # Never report argv.
                    self.assertTrue(output == (b'', b'') and proc.returncode == 0)
                    return json.loads(result) if result else None
                finally:
                    if proc.poll() is None:
                        proc.kill()

    def test_names_only(self):
        sub = self.root / '子目录'
        sub.mkdir()
        (sub / 'notes.txt').write_text('fixture contents must not cross the wire')
        (self.root / 'empty').touch()
        for n in ['.env', 'id_rsa', 'client.pem', 'vault.key', 'credentials.json', 'line\nbreak']:
            (self.root / n).touch()
        os.mkfifo(self.root / 'pipe')
        (self.root / 'outside').symlink_to(self.home)
        (self.root / 'linked-file').symlink_to(sub / 'notes.txt')
        self.assertEqual(self.exchange([]), {'rows': ['0子目录', '1empty'], 'more': False, 'skipped': True})
        self.assertEqual(self.exchange(['子目录']), {'rows': ['1notes.txt'], 'more': False, 'skipped': False})

    def test_invalid_requests(self):
        for parts in [['..'], ['.env'], ['/'], ['a/b'], ['a\\b'], ['x'] * 25, {'command': 'list'}, ['x' * 256], ['x' * 20000]]:
            self.assertIsNone(self.exchange(parts))
        self.assertIsNone(self.exchange([], 'wrong'))
        self.assertIsNone(self.exchange([], 'disconnect'))

    def test_no_follow_or_create(self):
        outside = self.home / 'outside'
        outside.mkdir()
        (outside / 'marker').touch()
        alias = self.root / 'alias'
        alias.mkdir()
        self.assertEqual(self.exchange([])['rows'], ['0alias'])
        alias.rmdir()
        alias.symlink_to(outside)
        self.assertIsNone(self.exchange(['alias']))
        self.root.rename(self.home / 'old-root')
        self.assertIsNone(self.exchange([]))
        self.assertFalse(self.root.exists())
        self.root.symlink_to(outside)
        self.assertIsNone(self.exchange([]))
        local = self.home / '.local'
        local.rename(self.home / 'redirected')
        local.symlink_to(self.home / 'redirected')
        self.root.unlink()
        self.root.mkdir()
        self.assertIsNone(self.exchange([]))

    def test_scan_cap(self):
        for i in range(101):
            (self.root / str(i)).touch()
        result = self.exchange([])
        self.assertTrue(result['more'])
        self.assertEqual(len(result['rows']), 100)


if __name__ == '__main__':
    unittest.main()
