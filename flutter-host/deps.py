"""Fetch only explicit artifacts from the publishers; cache and verify on every build."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent
CACHE = ROOT / 'cache'
ENGINE = '4d35714800b9266b6693a58e1225ecd7e9e45ed7'
V = '1.0.0-' + ENGINE
FLUTTER = 'https://storage.googleapis.com/download.flutter.io/io/flutter'
GOOGLE = 'https://dl.google.com/dl/android/maven2'
CENTRAL = 'https://repo.maven.apache.org/maven2'
# Android runtime jars/AARs for this embedding, not frontend plugins. Use JVM
# publications rather than the empty Kotlin multiplatform facade jars.
COORDS = '''
androidx.activity activity 1.8.1 aar
androidx.annotation annotation-jvm 1.8.1 jar
androidx.annotation annotation-experimental 1.4.0 aar
androidx.arch.core core-common 2.2.0 jar
androidx.arch.core core-runtime 2.2.0 aar
androidx.collection collection 1.1.0 jar
androidx.concurrent concurrent-futures 1.1.0 jar
androidx.core core 1.13.1 aar
androidx.core core-ktx 1.13.1 aar
androidx.customview customview 1.0.0 aar
androidx.drawerlayout drawerlayout 1.0.0 aar
androidx.emoji2 emoji2 1.2.0 aar
androidx.exifinterface exifinterface 1.4.1 aar
androidx.fragment fragment 1.7.1 aar
androidx.interpolator interpolator 1.0.0 aar
androidx.lifecycle lifecycle-common 2.7.0 jar
androidx.lifecycle lifecycle-common-java8 2.7.0 jar
androidx.lifecycle lifecycle-livedata 2.7.0 aar
androidx.lifecycle lifecycle-livedata-core 2.7.0 aar
androidx.lifecycle lifecycle-process 2.7.0 aar
androidx.lifecycle lifecycle-runtime 2.7.0 aar
androidx.lifecycle lifecycle-viewmodel 2.7.0 aar
androidx.lifecycle lifecycle-viewmodel-savedstate 2.7.0 aar
androidx.loader loader 1.0.0 aar
androidx.profileinstaller profileinstaller 1.3.1 aar
androidx.savedstate savedstate 1.2.1 aar
androidx.startup startup-runtime 1.1.1 aar
androidx.tracing tracing 1.2.0 aar
androidx.versionedparcelable versionedparcelable 1.1.1 aar
androidx.viewpager viewpager 1.0.0 aar
androidx.window window 1.2.0 aar
androidx.window window-core 1.2.0 aar
androidx.window window-java 1.2.0 aar
androidx.window.extensions.core core 1.0.0 aar
com.getkeepsafe.relinker relinker 1.4.5 aar
com.google.guava listenablefuture 1.0 jar
org.jetbrains annotations 23.0.0 jar
org.jetbrains.kotlin kotlin-stdlib 1.8.22 jar
org.jetbrains.kotlin kotlin-stdlib-jdk7 1.8.22 jar
org.jetbrains.kotlin kotlin-stdlib-jdk8 1.8.22 jar
org.jetbrains.kotlinx kotlinx-coroutines-core-jvm 1.7.3 jar
org.jetbrains.kotlinx kotlinx-coroutines-android 1.7.3 jar
'''


def artifacts():
    for name, module, digest in [
        ('engine.jar', 'arm64_v8a_release', 'cc4a9cb646284cd2fd08c9eaf13839e7181d944cacc5743956e21c3696db90a6'),
        ('embedding.jar', 'flutter_embedding_release', '80e643a0636f8e1fc7269cfc6ae573bdc8e3941251e72b4dce30d6dcd14d4c5b'),
    ]:
        yield CACHE / name, f'{FLUTTER}/{module}/{V}/{module}-{V}.jar', digest
    for line in COORDS.strip().splitlines():
        group, name, version, ext = line.split()
        repo = GOOGLE if group.startswith('androidx.') else CENTRAL
        file = f'{name}-{version}.{ext}'
        yield CACHE / f'{group}-{file}', f'{repo}/{group.replace(".", "/")}/{name}/{version}/{file}', None


def digest(path, algorithm='sha256'):
    with path.open('rb') as f:
        return hashlib.file_digest(f, algorithm).hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--fetch', action='store_true')
    args = parser.parse_args()
    CACHE.mkdir(exist_ok=True)
    lockfile = ROOT / 'dependencies.sha256'
    locked = {n: d for d, n in (line.split() for line in lockfile.read_text().splitlines())}
    curl = ['curl', '-q', '--proto', '=https', '-fsS', '--connect-timeout', '8', '--max-time', '90', '--retry', '2']

    def check(item):
        path, url, pin = item
        expected = locked[path.name]
        if pin and pin != expected:
            raise SystemExit(f'Conflicting engine pin: {path.name}')
        if not path.is_file():
            if not args.fetch:
                raise SystemExit(f'Missing {path.name}; run python deps.py --fetch first')
            tmp = path.with_suffix('.part')
            subprocess.run([*curl, '-o', tmp, url], check=True)
            if digest(tmp) != expected:
                raise SystemExit(f'Download digest mismatch: {path.name}')
            tmp.replace(path)
        actual = digest(path)
        if actual != expected:
            raise SystemExit(f'Cache digest mismatch: {path.name}')
        return f'{actual}  {path.name}'

    with ThreadPoolExecutor(max_workers=4) as pool:
        lines = list(pool.map(check, artifacts()))
    print(f'{len(lines)} release artifacts verified')


if __name__ == '__main__':
    main()
