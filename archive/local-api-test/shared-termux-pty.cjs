// Backend smoke test only: no Android window, network listener, credentials or agent.
const { createRequire } = require('node:module');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const assert = require('node:assert/strict');
const { once } = require('node:events');
const { EventEmitter } = require('node:events');

async function main() {
  const { HOME, PREFIX } = process.env;
  assert.equal(PREFIX, '/data/data/com.termux/files/usr');
  assert.notEqual(process.getuid(), 0);
  const pty = createRequire(path.join(PREFIX, 'lib/dsh-termux/package.json'))('node-pty');
  const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'shared-termux-pty-'));
  const children = [];
  try {
    fs.mkdirSync(path.join(temp, 'sub'));
    function open() {
      const term = pty.spawn(path.join(PREFIX, 'bin/bash'), ['--noprofile', '--norc', '-i'], {
        cwd: temp, env: { HOME, PREFIX, PATH: `${PREFIX}/bin:/system/bin`, HISTFILE: '/dev/null', PS1: '', TERM: 'dumb' },
      });
      const events = new EventEmitter(); let pending = '';
      term.onData(chunk => {
        pending += chunk;
        let i;
        while ((i = pending.indexOf('\n')) >= 0) {
          const line = pending.slice(0, i).replace(/\r$/, ''); pending = pending.slice(i+1);
          if (line.startsWith('RESULT:')) events.emit('answer', line.slice(7));
        }
      });
      const child = { term, exit: new Promise(resolve => term.onExit(resolve)), async ask(expression) {
        const reply = once(events, 'answer', { signal: AbortSignal.timeout(5000) });
        term.write(`printf '\\nRESULT:%s\\n' "${expression}"\n`);
        return (await reply)[0];
      } };
      children.push(child); return child;
    }
    const a = open(), b = open();
    const format = '$(id -u)|$HOME|$PREFIX|$(command -v git)|$(command -v pkg)';
    const expected = [process.getuid(), HOME, PREFIX, `${PREFIX}/bin/git`, `${PREFIX}/bin/pkg`].join('|');
    assert.equal(await a.ask(format), expected); assert.equal(await b.ask(format), expected);
    const first = await a.ask('$(tty)'), second = await b.ask('$(tty)');
    assert.match(first, /^\/dev\/pts\/\d+$/); assert.match(second, /^\/dev\/pts\/\d+$/); assert.notEqual(first, second);
    a.term.write('cd sub && LOCAL=first && printf shared > marker\n');
    assert.equal(await a.ask('$PWD|$LOCAL'), `${temp}/sub|first`);
    assert.equal(await b.ask('$PWD|${LOCAL-unset}|$(<sub/marker)'), `${temp}|unset|shared`);
    const pid = await b.ask('$$'); a.term.write('exit 0\n');
    assert.equal((await a.exit).exitCode, 0); assert.equal(await b.ask('$$'), pid);
    b.term.write('exit 0\n'); assert.equal((await b.exit).exitCode, 0);
    console.log(`PASS uid=${process.getuid()} ttys=${first},${second}; shared HOME/PREFIX/pkg/git/file; independent cwd, variable and exit`);
  } finally {
    for (const {term} of children) { try { term.kill(); } catch {} }
    fs.rmSync(temp, { recursive: true, force: true });
  }
}
main().catch(error => { console.error(error); process.exitCode = 1; });
