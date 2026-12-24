type Box = Pick<DOMRect, 'left' | 'top' | 'width' | 'height'>

export function cartFlight(photo: Box | null, button: Box, cart: Box, headerBottom: number, height: number) {
  // On small screens the gallery is often above the visible part of the page.
  const photoY = photo ? photo.top + photo.height / 2 : 0
  const source = photo && photoY > headerBottom && photoY < height ? photo : button
  return {
    startX: source.left + source.width / 2,
    startY: source.top + source.height / 2,
    endX: cart.left + cart.width / 2,
    endY: cart.top + cart.height / 2,
  }
}
