// The APK owns stdin. Android can kill its JVM without running a shutdown hook.
if (require('node:worker_threads').isMainThread &&
    process.argv[1] === require('node:path').join(__dirname, 'lib/bin.js')) {
  process.stdin.once('end', () => process.kill(process.pid, 'SIGTERM'));
  process.stdin.resume();
}
