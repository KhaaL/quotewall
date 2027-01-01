// One text with the license of every shipped part. The build puts it into the package.
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'

const root = new URL('..', import.meta.url).pathname
const text = (dir, names) => names.map((n) => `==== ${n} ====\n${readFileSync(join(root, dir, n), 'utf8')}`)

const files = (dir) => readdirSync(join(root, dir)).filter((n) => n.endsWith('.txt')).sort()

export function licenses() {
  return [...text('.', ['THIRD_PARTY_NOTICES.md']), ...text('licenses', files('licenses')), ...text('licenses/fonts', files('licenses/fonts')), ...text('.', ['LICENSE'])].join('\n\n')
}
