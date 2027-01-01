// Runs the native app's Java engine and Blood code on a desktop Java VM. Usage: node tests/native/run.mjs [--keep]
// --keep reuses the last Blood library.
// Needs Java 21 and a C compiler, and the jars and fonts that tools/native.mjs downloads.
import { cpSync, mkdirSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { JARS, cache, fetched, root, run } from '../../tools/apk.mjs'

const desk = join(root, '.build/desk')
const library = join(desk, 'libapp.so')
if (!process.argv.includes('--keep')) build()
for (const name of ['phone', 'classes', 'keys.p12']) rmSync(join(desk, name), { recursive: true, force: true })

function build() {
  rmSync(desk, { recursive: true, force: true })
  mkdirSync(join(desk, 'native'), { recursive: true })
  for (const name of ['core', 'native/ui', 'native/android']) cpSync(join(root, name), join(desk, name), { recursive: true })
  cpSync(join(root, 'tests/native/desk.c'), join(desk, 'native/android/desk.c'))

  // The same package with a desktop stand-in for Blood's Android host and the VM's own JNI headers.
  const home = process.env.JAVA_HOME
  const java = home || join(run('readlink', ['-f', run('which', ['java']).toString().trim()]).toString().trim(), '../..')
  mkdirSync(join(desk, 'native/android/jdk/android'), { recursive: true })
  cpSync(join(java, 'include/jni.h'), join(desk, 'native/android/jdk/jni.h'))
  cpSync(join(java, 'include/linux/jni_md.h'), join(desk, 'native/android/jdk/jni_md.h'))
  writeFileSync(join(desk, 'native/android/jdk/android/log.h'), '#pragma once\n#include <stdio.h>\n#define ANDROID_LOG_ERROR 6\n#define __android_log_print(level, tag, ...) (fprintf(stderr, "%s: ", tag), fprintf(stderr, __VA_ARGS__), fputc(10, stderr))\n')
  const manifest = join(desk, 'native/android/package.blood')
  writeFileSync(manifest, readFileSync(manifest, 'utf8')
    .replace(/c_sources: \[.*\]/, 'c_sources: ["bridge.c", "desk.c"]').replace('include_dirs: ["android"]', 'include_dirs: ["jdk"]')
    .replace(/c_flags: \[.*\]/, 'c_flags: ["-std=c23", "-D_GNU_SOURCE"]').replace(/libs: \["android".*\]/, 'libs: []'))
  writeFileSync(join(desk, 'workspace.blood'), readFileSync(join(root, 'workspace.blood'), 'utf8').replace(/members: \[[^\]]*\]/, 'members: ["core", "native/ui", "native/android"]'))
  run('blood', ['pkg', 'lock'], { cwd: desk })
  run('blood', ['build', 'qw.android.main', '--emit', 'cdylib', '-o', library], { cwd: desk })
}

// Every event name in the interface needs a branch in the core. `Native` answers this one itself.
const text = (dir) => readdirSync(join(root, dir)).filter((n) => n.endsWith('.blood') && !n.endsWith('_tests.blood')).map((n) => readFileSync(join(root, dir, n), 'utf8')).join('\n')
const handled = new Set([...text('core/app').matchAll(/^\s*((?:"\w+"(?: \| )?)+) => /gm)].flatMap((m) => m[1].match(/\w+/g))).add('licenses_text')
const unknown = [...text('native/ui').matchAll(/\b(?:act|submit)\("(\w+)"/g)].map((m) => m[1]).filter((n) => !handled.has(n))
if (unknown.length) throw new Error(`The core does not handle: ${[...new Set(unknown)].join(', ')}`)

const files = (path) => statSync(path).isDirectory() ? readdirSync(path).flatMap((n) => files(join(path, n))) : [path]
const real = ['Engine', 'Studio', 'Store', 'Net', 'Failure'].map((n) => join(root, `native/android/java/app/quotewall/${n}.java`))
const classes = join(desk, 'classes')
const sdk = fetched(...JARS.sdk)
run('javac', ['-nowarn', '-Xlint:none', '-cp', sdk, '-d', classes, ...real, ...files(join(root, 'tests/native')).filter((n) => n.endsWith('.java'))])
const keys = join(desk, 'keys.p12')
const quiet = { stdio: ['ignore', 'pipe', 'pipe'] }
run('keytool', ['-genkeypair', '-alias', 'localhost', '-keyalg', 'EC', '-dname', 'CN=localhost', '-ext', 'san=dns:localhost', '-validity', '2', '-storetype', 'PKCS12', '-keystore', keys, '-storepass', 'secret'], quiet)
run('java', ['-Djava.awt.headless=true', `-Djavax.net.ssl.trustStore=${keys}`, '-Djavax.net.ssl.trustStorePassword=secret', '-cp', `${classes}:${sdk}`, 'app.quotewall.Main',
  library, join(desk, 'phone'), join(root, 'examples'), join(cache, 'native/assets/fonts'), keys], { stdio: 'inherit', timeout: 120_000 })
