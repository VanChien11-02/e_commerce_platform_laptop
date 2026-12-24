export function getLaptopPose(distance: number, travel: number) {
  const t = travel > 0 ? Math.max(0, Math.min(1, distance / travel)) : 1
  // Ease both ends without introducing time lag when scrolling backwards.
  const progress = t * t * (3 - 2 * t)
  return {
    opening: 42 + 62 * progress,
    yaw: 37 * progress - 37,
    progress,
  }
}
