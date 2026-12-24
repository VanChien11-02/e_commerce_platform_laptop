import { existsSync, writeFileSync } from 'node:fs'

// Cache the official webfont for this site without redistributing it through Git.
const file = new URL('../public/fonts/CabinetGrotesk-Variable.woff2', import.meta.url)
if (!existsSync(file)) {
  try {
    const signal = AbortSignal.timeout(12000)
    const css = await fetch('https://api.fontshare.com/v2/css?f[]=cabinet-grotesk@1&display=swap', { signal })
    const src = (await css.text()).match(/\/\/cdn\.fontshare\.com\/wf\/[\w/-]+\.woff2/)?.[0]
    if (!src) throw new Error('Cabinet Grotesk WOFF2 missing from Fontshare CSS')
    const response = await fetch(`https:${src}`, { signal })
    const font = Buffer.from(await response.arrayBuffer())
    if (!response.ok || font.toString('ascii', 0, 4) !== 'wOF2') throw new Error('Invalid webfont')
    writeFileSync(file, font)
  } catch (error) {
    console.warn('Cabinet Grotesk unavailable. Using system fonts.', error.message)
  }
}
