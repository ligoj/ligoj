/*
 * Colour contrast (WCAG 2) and the readable variant of a key colour for text.
 *
 * A theme keeps its brand colours for fills (buttons, the sidebar). Used as text, a tonal chip or an icon on the
 * theme surface, a colour needs 4.5:1: textSafe() moves its lightness, hue and saturation kept, until it reaches it.
 */

/** The text contrast of WCAG AA. */
export const AA = 4.5

const rgbOf = (hex) => [1, 3, 5].map((i) => Number.parseInt(hex.slice(i, i + 2), 16))
const channel = (c) => {
  const v = c / 255
  return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4
}

/** WCAG relative luminance of a `#rrggbb` colour. */
export function luminance(hex) {
  const [r, g, b] = rgbOf(hex).map(channel)
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** WCAG contrast ratio of two `#rrggbb` colours, from 1 to 21, in any order. */
export function contrastRatio(a, b) {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x)
  return (hi + 0.05) / (lo + 0.05)
}

function toHsl(hex) {
  const [r, g, b] = rgbOf(hex).map((c) => c / 255)
  const max = Math.max(r, g, b)
  const min = Math.min(r, g, b)
  const l = (max + min) / 2
  const d = max - min
  if (!d) return [0, 0, l]
  const s = d / (1 - Math.abs(2 * l - 1))
  const h = max === r ? ((g - b) / d) % 6 : max === g ? (b - r) / d + 2 : (r - g) / d + 4
  return [(h * 60 + 360) % 360, s, l]
}

function toHex([h, s, l]) {
  const c = (1 - Math.abs(2 * l - 1)) * s
  const x = c * (1 - Math.abs(((h / 60) % 2) - 1))
  const m = l - c / 2
  const [r, g, b] = h < 60 ? [c, x, 0] : h < 120 ? [x, c, 0] : h < 180 ? [0, c, x] : h < 240 ? [0, x, c] : h < 300 ? [x, 0, c] : [c, 0, x]
  return '#' + [r, g, b].map((v) => Math.round((v + m) * 255).toString(16).padStart(2, '0')).join('')
}

/** HSL hue of a `#rrggbb` colour, in degrees. */
export function hueOf(hex) {
  return toHsl(hex)[0]
}

/**
 * The readable variant of a colour used as text.
 *
 * @param {string} color The brand colour, `#rrggbb`.
 * @param {string[]} grounds The colours the text sits on (surface, background).
 * @param {boolean} dark Whether the grounds are dark: the colour is then lightened, else darkened.
 * @returns {string} The colour itself when readable on every ground, else the closest lighter or darker one reaching 4.5:1.
 */
export function textSafe(color, grounds, dark) {
  const readable = (c) => grounds.every((g) => contrastRatio(c, g) >= AA)
  if (readable(color)) return color
  const [h, s, l] = toHsl(color)
  for (let step = 1; step <= 200; step++) {
    const candidate = toHex([h, s, Math.min(1, Math.max(0, l + (dark ? step : -step) * 0.005))])
    if (readable(candidate)) return candidate
  }
  return dark ? '#ffffff' : '#000000'
}
