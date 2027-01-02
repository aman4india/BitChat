// Renders the Play Store graphics: node play-store/source/build.js (needs Playwright)
const { chromium } = require('playwright'), fs = require('fs'), path = require('path')
const out = path.join(__dirname, '..'), font = path.join(__dirname, '../../app/src/main/res/font/anek_latin.ttf')
const NAME = 'BackRow', TAGLINE = 'Class chat that works<br>without internet'
const data = (f, t) => `data:${t};base64,${fs.readFileSync(f).toString('base64')}`
const css = `@font-face{font-family:Anek;src:url(${data(font, 'font/ttf')});font-weight:100 800;font-stretch:75% 125%}
*{margin:0;box-sizing:border-box}body{font-family:Anek;overflow:hidden;position:relative}`

// Seats seen from above. The back row is lit, and one seat in it is talking.
function seats(cols, rows, talker, size, gap) {
  const step = size + gap, r = size * 0.3
  let s = ''
  for (let y = 0; y < rows; y++) for (let x = 0; x < cols; x++) {
    const back = y === rows - 1, X = x * step, Y = y * step
    if (back && x === talker) {
      s += `<path fill="#FFB31A" d="M${X + r} ${Y}h${size - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}v${size - 2 * r}a${r} ${r} 0 0 1 ${-r} ${r}h${-(size * 0.28)}l${-size * 0.3} ${size * 0.27}v${-size * 0.27}a${r * 0.94} ${r} 0 0 1 ${-(size - size * 0.58 - r)} ${-r}v${-(size - 2 * r)}a${r} ${r} 0 0 1 ${r} ${-r}z"/>`
    } else s += `<rect x="${X}" y="${Y}" width="${size}" height="${size}" rx="${r}" fill="${back ? '#fff' : '#5A64EE'}"/>`
  }
  const w = cols * step - gap, h = rows * step - gap + size * 0.27
  return { w, h, svg: `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="0 0 ${w} ${h}">${s}</svg>` }
}

const shots = [
  ['1-home', "See who's around,<br>no internet needed", 'blue'],
  ['2-group', 'Keep the study group<br>going when wifi drops', 'light'],
  ['3-waiting', 'Out of range? Your text<br>sends when it can', 'light'],
  ['4-friend', 'Add a classmate<br>with one scan', 'blue'],
  ['5-status-open', 'Post a status that<br>disappears in 24 hours', 'light'],
  ['6-dark', 'Made for late-night<br>study sessions', 'dark'],
]
const look = { blue: ['#2A35D8', '#fff'], light: ['#E4E7F8', '#14163A'], dark: ['#0F1129', '#ECEDFB'] }

;(async () => {
  const browser = await chromium.launch(), page = await browser.newPage()
  const render = async (file, width, height, html) => {
    await page.setViewportSize({ width, height })
    await page.setContent(`<style>${css}body{width:${width}px;height:${height}px}</style>${html}`)
    await page.evaluate(() => document.fonts.ready)
    await page.screenshot({ path: path.join(out, file) })
  }
  const i = seats(3, 3, 1, 100, 24)
  await render('icon-512.png', 512, 512, `<style>body{background:#2A35D8;display:grid;place-items:center}</style>${i.svg}`)
  const f = seats(5, 4, 1, 92, 22)
  await render('feature-graphic-1024x500.png', 1024, 500, `<style>body{background:#2A35D8;color:#fff}
    h1{position:absolute;left:64px;top:140px;font-size:104px;line-height:1;font-weight:800;font-stretch:125%;letter-spacing:-3px}
    p{position:absolute;left:68px;top:264px;font-size:38px;line-height:1.22;font-weight:500}
    svg{position:absolute;left:640px;top:-26px}</style><h1>${NAME}</h1><p>${TAGLINE}</p>${f.svg}`)
  for (const [n, text, kind] of shots) {
    const [bg, fg] = look[kind]
    await render(`screenshots/${n}.png`, 1080, 1920, `<style>body{background:${bg};color:${fg}}
      h1{position:absolute;top:96px;width:100%;text-align:center;font-size:80px;line-height:1.1;font-weight:750;font-stretch:110%;letter-spacing:-1px}
      .p{position:absolute;left:150px;top:346px;width:780px;height:1534px;border:14px solid #14163A;outline:3px solid ${kind === 'light' ? 'transparent' : '#5A64EE'};border-radius:64px;overflow:hidden;background:#14163A}
      img{width:752px;display:block}</style><h1>${text}</h1><div class="p"><img src="${data(path.join(__dirname, 'screens', n + '.png'), 'image/png')}"></div>`)
  }
  await browser.close()
})()
