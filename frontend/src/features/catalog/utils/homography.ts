export type Point2D = [number, number]

// Exact normalized inner bezel corners measured on studio-laptop-hero.jpg (1344x756)
export const HERO_SCREEN_CORNERS_NORM: Point2D[] = [
  [390 / 1344, 214 / 756], // TL
  [786 / 1344, 203 / 756], // TR
  [822 / 1344, 463 / 756], // BR
  [424 / 1344, 502 / 756], // BL
]

export function computeHomographyCoefficients(w: number, h: number, dst: Point2D[]): number[] {
  const src: Point2D[] = [
    [0, 0],
    [w, 0],
    [w, h],
    [0, h],
  ]
  const A: number[][] = []
  const b: number[] = []

  for (let i = 0; i < 4; i++) {
    const [x, y] = src[i]
    const [u, v] = dst[i]
    A.push([x, y, 1, 0, 0, 0, -u * x, -u * y])
    b.push(u)
    A.push([0, 0, 0, x, y, 1, -v * x, -v * y])
    b.push(v)
  }

  const n = 8
  for (let i = 0; i < n; i++) {
    let maxRow = i
    for (let k = i + 1; k < n; k++) {
      if (Math.abs(A[k][i]) > Math.abs(A[maxRow][i])) maxRow = k
    }
    ;[A[i], A[maxRow]] = [A[maxRow], A[i]]
    ;[b[i], b[maxRow]] = [b[maxRow], b[i]]
    const piv = A[i][i]
    for (let j = i; j < n; j++) A[i][j] /= piv
    b[i] /= piv
    for (let k = 0; k < n; k++) {
      if (k === i) continue
      const f = A[k][i]
      for (let j = i; j < n; j++) A[k][j] -= f * A[i][j]
      b[k] -= f * b[i]
    }
  }

  return b
}

export function applyHomography(h: number[], x: number, y: number): Point2D {
  const denom = h[6] * x + h[7] * y + 1
  return [(h[0] * x + h[1] * y + h[2]) / denom, (h[3] * x + h[4] * y + h[5]) / denom]
}

export function computeMatrix3d(w: number, h: number, dst: Point2D[]): string {
  const [h0, h1, h2, h3, h4, h5, h6, h7] = computeHomographyCoefficients(w, h, dst)
  const m = [
    h0, h3, 0, h6,
    h1, h4, 0, h7,
    0, 0, 1, 0,
    h2, h5, 0, 1,
  ]
  return `matrix3d(${m.map(v => Number(v.toFixed(7))).join(',')})`
}
