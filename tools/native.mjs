// Builds the native Android app: Blood draws the interface. Usage: node tools/native.mjs
// tools/apk.mjs lists what this needs. Blood also needs ANDROID_NDK_HOME: a real Android NDK, or
// the folder that tools/android-sysroot.sh makes.
import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { cache, fetched, pack, root, run, workspace } from './apk.mjs'
import { licenses } from './licenses.mjs'

// The original fonts, unmodified.
const FONTS = 'https://raw.githubusercontent.com/google/fonts/d50d12f162efc7bde4ce60f64b03949c56c9f317'
const FACES = [
  ['Inter', 'ofl/inter/Inter[opsz,wght].ttf', '29160a80ff49ddcab2c97711247e08b1fab27a484a329ce8b813d820dc559031'],
  ['Inter-Italic', 'ofl/inter/Inter-Italic[opsz,wght].ttf', 'acd98e64795781b2058f07b18475e0ecee2a0fe2b42a49e2f9e37d0d6bf66ce6'],
  ['Lora', 'ofl/lora/Lora[wght].ttf', '822a6621ccbe8d97d20ac88c1c41f5615c9c2c202eaa75f272cd452aac6475a7'],
  ['Lora-Italic', 'ofl/lora/Lora-Italic[wght].ttf', '22d8d8854b53807aa664ca34f2031a9ed57a1d0dea296b8b96cdd3aad937a2b3'],
  ['Montserrat', 'ofl/montserrat/Montserrat[wght].ttf', '0f7b311b2f3279e4eef9b2f968bcdbab6e28f4daeb1f049f4f278a902bcd82f7'],
  ['Montserrat-Italic', 'ofl/montserrat/Montserrat-Italic[wght].ttf', '51607f316bc020e59f03cbf51543eecffbea501c0b31d73e5b82927c5cca442c'],
  ['PlayfairDisplay', 'ofl/playfairdisplay/PlayfairDisplay[wght].ttf', 'c40f2293766a503bc70cce9e512ef844a4ccb7cbcde792fe2ea31d191917d8d6'],
  ['PlayfairDisplay-Italic', 'ofl/playfairdisplay/PlayfairDisplay-Italic[wght].ttf', 'a5e26dc5e2e77fb2803a0bf02fd4f81ee136ec8dea863ccdb0c59a263b21378b'],
  ['CormorantGaramond', 'ofl/cormorantgaramond/CormorantGaramond[wght].ttf', 'b20b7d9626dd956b2c5e558692ad328b1f19e3275e2782db4fa07670d83f35e0'],
  ['CormorantGaramond-Italic', 'ofl/cormorantgaramond/CormorantGaramond-Italic[wght].ttf', '0f48ea6abb2084537854f7174c470991a463b13036309e3b50a81511611c530d'],
  ['Cinzel', 'ofl/cinzel/Cinzel[wght].ttf', 'f4d83d34d1f6c741193e4acf4b3dff9531e5a67b6aa65228d00a7db72a4e0f34'],
  ['RobotoSlab', 'apache/robotoslab/RobotoSlab[wght].ttf', '786ae192477447d33c6672c3055fba7cbfe45184c9a79e77a14f15716ca05b16'],
  ['SpecialElite', 'apache/specialelite/SpecialElite-Regular.ttf', 'a776fcb4ceb8bdf03e2967688ebdad42680de5b91a7e62c17e718ae212d14bc4'],
  ['JosefinSans', 'ofl/josefinsans/JosefinSans[wght].ttf', '9255abdb5f393bc51e101abbd07a716a977fd3e15472b1b84b260f426a342bfd'],
  ['JosefinSans-Italic', 'ofl/josefinsans/JosefinSans-Italic[wght].ttf', 'c22b42ca690be7ea07d04415ac70b48603dff88e854738cba4bd87027b905ef1'],
  ['Oswald', 'ofl/oswald/Oswald[wght].ttf', '5b38c246e255a12f5712d640d56bcced0472466fc68983d2d0410ec0457c2817'],
  ['Caveat', 'ofl/caveat/Caveat[wght].ttf', '0bdb6b660482d31531b3945849fba5916b3ef8695da7024a9e6b9ee3c4157988'],
  ['DancingScript', 'ofl/dancingscript/DancingScript[wght].ttf', '21808625578fe8d8cd10cb684be546dca077b27cd03a53a2f1ec11dc743c924c'],
  ['GrenzeGotisch', 'ofl/grenzegotisch/GrenzeGotisch[wght].ttf', '701b299d8dc002a2b4bea2ff0f1272c0e4081a2835914354804565c410d0c637'],
]

// The editor offers what core/domain/composition.blood lists. Each entry needs its files here.
const listed = [...readFileSync(join(root, 'core/domain/composition.blood'), 'utf8').matchAll(/FontFamily \{ name: "([^"]+)",.*italic: (true|false)/g)]
  .flatMap(([, name, italic]) => [name.replaceAll(' ', ''), ...(italic === 'true' ? [`${name.replaceAll(' ', '')}-Italic`] : [])])
if (listed.toSorted().join() !== FACES.map(([name]) => name).toSorted().join()) throw new Error('FACES differs from FONTS in core/domain/composition.blood')

const work = workspace('native')
mkdirSync(join(work, 'assets/fonts'))
mkdirSync(join(work, 'so/lib/arm64-v8a'), { recursive: true })
for (const [name, path, hash] of FACES) copyFileSync(fetched(`${FONTS}/${encodeURI(path).replaceAll('[', '%5B').replaceAll(']', '%5D').replaceAll(',', '%2C')}`, hash, `${name}.ttf`), join(work, `assets/fonts/${name}.ttf`))
writeFileSync(join(work, 'assets/licenses.txt'), licenses())
copyFileSync(join(root, 'data/classics.json'), join(work, 'assets/classics.json'))
// The sample wallpapers. Their small versions serve only the image list on a server.
copyFileSync(join(root, 'examples/wallpapers.json'), join(work, 'assets/wallpapers.json'))
mkdirSync(join(work, 'assets/wallpapers'))
for (const { url } of JSON.parse(readFileSync(join(root, 'examples/wallpapers.json'), 'utf8')).wallpapers) copyFileSync(join(root, 'examples', url), join(work, 'assets', url))
run('blood', ['build', 'qw.android.main', '--emit', 'cdylib', '--target', 'android-arm64', '-o', join(work, 'so/lib/arm64-v8a/libapp.so')], { cwd: root })
pack({
  work, name: 'quotewall', version: '0.22.0', code: 31, manifest: 'native/android/AndroidManifest.xml', classpath: 'sdk', libs: join(work, 'so'),
  java: ['native/android/java'],
})
