import { describe, expect, it } from 'vitest'
import { applyHomography, computeHomographyCoefficients, computeMatrix3d, HERO_SCREEN_CORNERS_NORM } from './homography'

describe('StudioLaptopHero homography math', () => {
  it('maps 4 rectangle corners onto target quad within 0.01px error', () => {
    const w = 480
    const h = 300
    const rw = 1200
    const rh = 675
    const dst = HERO_SCREEN_CORNERS_NORM.map(([nx, ny]): [number, number] => [nx * rw, ny * rh])

    const coeffs = computeHomographyCoefficients(w, h, dst)
    const src: [number, number][] = [
      [0, 0],
      [w, 0],
      [w, h],
      [0, h],
    ]

    src.forEach(([x, y], idx) => {
      const [u, v] = applyHomography(coeffs, x, y)
      expect(Math.abs(u - dst[idx][0])).toBeLessThan(0.01)
      expect(Math.abs(v - dst[idx][1])).toBeLessThan(0.01)
    })

    const css = computeMatrix3d(w, h, dst)
    expect(css.startsWith('matrix3d(')).toBe(true)
    expect(css.endsWith(')')).toBe(true)
  })
})
