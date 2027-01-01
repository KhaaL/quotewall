// Compiles, packs and signs an Android app. Used by native.mjs.
// Needs Java 21, and aapt2, zipalign and apksigner (Ubuntu: apt install aapt zipalign apksigner).
// No Android SDK is used: the jars come from Maven Central and are checked against recorded hashes.
//
// Signing: QUOTEWALL_KEYSTORE names a PKCS12 file and QUOTEWALL_KEY_PASSWORD holds its password.
// Android accepts an update only when it has the same key as the installed app.
// QUOTEWALL_UNSIGNED=1 leaves the APK unsigned, for the Release workflow to sign.
import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, readdirSync, renameSync, rmSync, statSync } from 'node:fs'
import { join } from 'node:path'

export const root = new URL('..', import.meta.url).pathname
export const cache = join(root, '.build/android')

const CENTRAL = 'https://repo1.maven.org/maven2'
export const JARS = {
  // The Android 13 class library with its resources, used only to compile against. The table in
  // later ones is too new for the aapt2 that Ubuntu 24.04 ships.
  android: [`${CENTRAL}/org/robolectric/android-all/13-robolectric-9030017/android-all-13-robolectric-9030017.jar`, '6e67dca81d30295e31ee6a28cfb601b6b66aaeaee51a92386ed099a64cea5996'],
  // The Android 15 classes, for BloodView.
  sdk: [`${CENTRAL}/org/robolectric/android-all/15-robolectric-14663667-2/android-all-15-robolectric-14663667-2.jar`, '34ffc4b2ab328bb255d5e4752a20d50f815a739dbe4340b6819057b2f56cc132'],
  // Turns Java classes into Android's dex format. It understands Java 8 without lambdas.
  dx: [`${CENTRAL}/com/jakewharton/android/repackaged/dalvik-dx/16.0.1/dalvik-dx-16.0.1.jar`, '1e4b645628e3bdb097b5331d669e177ef235a551582a8c646dbe36865e541907'],
}

export const run = (tool, args, options = {}) => execFileSync(tool, args, { stdio: ['ignore', 'pipe', 'inherit'], ...options })

/** Downloads `url` once and checks it. Returns the local path. */
export function fetched(url, want, name = url.split('/').at(-1)) {
  mkdirSync(cache, { recursive: true })
  const file = join(cache, name)
  if (!existsSync(file)) run('curl', ['-fsSL', '-o', file, url])
  if (createHash('sha256').update(readFileSync(file)).digest('hex') !== want) throw new Error(`${file} has the wrong hash. Delete it and try again.`)
  return file
}

const javaFiles = (path) => statSync(path).isDirectory() ? readdirSync(path).flatMap((n) => javaFiles(join(path, n))) : [path]

/** An empty folder for one build. */
export function workspace(name) {
  const work = join(cache, name)
  rmSync(work, { recursive: true, force: true })
  for (const dir of ['classes', 'assets']) mkdirSync(join(work, dir), { recursive: true })
  return work
}

/**
 * `work` holds the assets. `java` lists source files and folders, `libs` a folder with `lib/ABI/*.so`.
 */
export function pack({ work, name, version, code, manifest, java, classpath, libs }) {
  const { QUOTEWALL_KEYSTORE: keystore, QUOTEWALL_KEY_PASSWORD: password, QUOTEWALL_UNSIGNED } = process.env
  const unsigned = QUOTEWALL_UNSIGNED === '1'
  if (!unsigned && (!keystore || !password)) throw new Error('Set QUOTEWALL_KEYSTORE and QUOTEWALL_KEY_PASSWORD. docs/android.md shows how to make a key.')
  const [android, dx] = [fetched(...JARS.android), fetched(...JARS.dx)]
  const classes = join(work, 'classes')
  run('javac', ['-nowarn', '-Xlint:-options', '--release', '8', '-classpath', fetched(...JARS[classpath]), '-d', classes, ...java.flatMap((p) => javaFiles(join(root, p)))])
  run('java', ['--add-exports', 'java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED', join(root, 'tools/Desugar.java'), classes])
  run('java', ['-cp', dx, 'com.android.dx.command.Main', '--dex', '--min-sdk-version=29', `--output=${join(work, 'classes.dex')}`, classes])

  run('aapt2', ['compile', '--dir', join(root, 'native/android/res'), '-o', join(work, 'res.zip')])
  const bare = join(work, 'bare.apk')
  // Android maps fonts straight from the package, so they stay uncompressed.
  run('aapt2', ['link', '-o', bare, '-I', android, '--manifest', join(root, manifest), '-A', join(work, 'assets'), '-0', 'ttf',
    '--min-sdk-version', '29', '--target-sdk-version', '35', '--version-code', String(code), '--version-name', version, join(work, 'res.zip')])
  run('zip', ['-q', '-j', bare, join(work, 'classes.dex')])
  if (libs) run('zip', ['-q', '-r', bare, 'lib'], { cwd: libs })
  const aligned = join(work, 'aligned.apk')
  run('zipalign', ['-f', '4', bare, aligned])
  const out = join(root, `.build/${name}-${version}${unsigned ? '-unsigned' : ''}.apk`)
  const signed = unsigned ? aligned : join(work, 'signed.apk')
  if (!unsigned) run('apksigner', ['sign', '--ks', keystore, '--ks-type', 'PKCS12', '--ks-pass', 'env:QUOTEWALL_KEY_PASSWORD', '--min-sdk-version', '29', '--out', signed, aligned])
  if (!unsigned) run('apksigner', ['verify', '--min-sdk-version', '29', signed])
  renameSync(signed, out)
  console.log(`${out}: ${(statSync(out).size / 1e6).toFixed(1)} MB, version ${version}`)
}
