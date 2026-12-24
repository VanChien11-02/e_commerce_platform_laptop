import { describe, expect, it } from 'vitest'
import { cartFlight } from './cartFlight'

const cart = { left: 290, top: 32, width: 20, height: 16 }
const button = { left: 40, top: 530, width: 280, height: 40 }
const photo = { left: 20, top: 180, width: 260, height: 200 }

describe('Add to cart thumbnail', () => {
  it('flies from the displayed product to the actual cart icon', () => {
    expect(cartFlight(photo, button, cart, 100, 720)).toEqual({
      startX: 150, startY: 280, endX: 300, endY: 40,
    })
  })

  it('starts at the button when the product is behind the sticky header or outside the screen', () => {
    for (const top of [-70, -800, 760]) {
      expect(cartFlight({ ...photo, top }, button, cart, 100, 720)).toMatchObject({
        startX: 180, startY: 550,
      })
    }
  })

  it('still animates without a product photo', () => {
    expect(cartFlight(null, button, cart, 100, 720)).toMatchObject({ startX: 180, startY: 550 })
  })
})
