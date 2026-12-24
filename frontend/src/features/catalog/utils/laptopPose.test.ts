import { describe, expect, it } from 'vitest'
import { getLaptopPose } from './laptopPose'

describe('Studio laptop scroll', () => {
  it('starts partly open at an angle and finishes open, facing the shopper', () => {
    const start = getLaptopPose(0, 600)
    const end = getLaptopPose(600, 600)
    expect(start.opening).toBeGreaterThan(0)
    expect(start.opening).toBeLessThan(90)
    expect(Math.abs(start.yaw)).toBeGreaterThan(0)
    expect(end.opening).toBeGreaterThan(90)
    expect(end.opening).toBeLessThan(120)
    expect(end.yaw).toBe(0)
  })

  it('opens and straightens progressively, following the same path back up', () => {
    const poses = [0, 120, 240, 360, 480, 600].map(y => getLaptopPose(y, 600))
    for (const [index, pose] of poses.slice(1).entries()) {
      expect(pose.opening).toBeGreaterThan(poses[index].opening)
      expect(Math.abs(pose.yaw)).toBeLessThan(Math.abs(poses[index].yaw))
    }
    expect(getLaptopPose(240, 600)).toEqual(poses[2])
    expect(getLaptopPose(120, 300)).toEqual(poses[2])
  })

  it('clamps overscroll and shows the open laptop when there is no scroll range', () => {
    expect(getLaptopPose(-40, 300)).toEqual(getLaptopPose(0, 300))
    expect(getLaptopPose(700, 300)).toEqual(getLaptopPose(300, 300))
    expect(getLaptopPose(0, 0)).toEqual(getLaptopPose(300, 300))
  })
})
