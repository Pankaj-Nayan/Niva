import { describe, expect, test } from "vitest";

import { BONES, poseAt, WAVE_SECONDS, waveWeight } from "@/features/receptionist-motion";
import { isNivaSpeaking, onNivaSpeaking, setNivaSpeaking } from "@/lib/niva-speaking";

describe("Niva's wave", () => {
  test("raises the arm, holds it for the waves and lowers it again", () => {
    expect(waveWeight(null)).toBe(0);
    expect(waveWeight(0)).toBe(0);
    expect(waveWeight(0.2)).toBeGreaterThan(0);
    expect(waveWeight(0.2)).toBeLessThan(1);
    expect(waveWeight(WAVE_SECONDS / 2)).toBe(1);
    expect(waveWeight(WAVE_SECONDS - 0.1)).toBeLessThan(1);
    expect(waveWeight(WAVE_SECONDS)).toBe(0);
    expect(waveWeight(WAVE_SECONDS + 5)).toBe(0);
  });

  test("uses the right arm only, and the hand swings from side to side", () => {
    const resting = poseAt(1, null, null);
    const swings = [0.6, 0.75, 0.9, 1.05, 1.2].map((age) => poseAt(1, age, null));
    for (const waving of swings) {
      expect(waving.bones.rightUpperArm.z).toBeLessThan(resting.bones.rightUpperArm.z); // up from her side
      expect(waving.bones.leftUpperArm).toEqual(resting.bones.leftUpperArm);
      expect(waving.happy).toBeGreaterThan(resting.happy);
    }
    const elbow = swings.map((pose) => pose.bones.rightLowerArm.z);
    expect(Math.max(...elbow) - Math.min(...elbow)).toBeGreaterThan(0.3);
  });

  test("after the wave she is back at rest", () => {
    expect(poseAt(4, WAVE_SECONDS, null)).toEqual(poseAt(4, null, null));
  });
});

describe("Niva at rest", () => {
  test("has the pose of the still at the start, so the model replaces it without a jump", () => {
    const first = poseAt(0, null, null);
    expect(first).toEqual(poseAt(0, null, null));
    expect(first.hipsShift).toBe(0);
    expect(first.aa).toBe(0);
    expect(first.bones.leftUpperArm.z).toBeLessThan(-1); // arms down, not the T-pose
    expect(first.bones.rightUpperArm.z).toBeGreaterThan(1);
  });

  test("breathes and shifts her weight a little, never more than a few degrees", () => {
    for (let time = 0; time < 20; time += 0.37) {
      const pose = poseAt(time, null, null);
      for (const bone of ["hips", "spine", "chest", "upperChest", "neck", "head"] as const) {
        const { x, y, z } = pose.bones[bone];
        expect(Math.max(Math.abs(x), Math.abs(y), Math.abs(z))).toBeLessThan(0.06);
      }
      expect(Math.abs(pose.hipsShift)).toBeLessThanOrEqual(0.012);
    }
    expect(poseAt(2, null, null).hipsShift).not.toBe(poseAt(6, null, null).hipsShift);
  });

  test("gives every bone a rotation", () => {
    const pose = poseAt(3, 1, 1);
    expect(Object.keys(pose.bones).sort()).toEqual([...BONES].sort());
  });
});

describe("Niva's mouth", () => {
  test("is closed unless she speaks, and opens and closes while she does", () => {
    expect(poseAt(3, null, null).aa).toBe(0);
    const openings = Array.from({ length: 40 }, (_, step) => poseAt(3, null, step * 0.05).aa);
    expect(Math.max(...openings)).toBeGreaterThan(0.4);
    expect(Math.min(...openings)).toBe(0);
    expect(openings.every((open) => open >= 0 && open <= 1)).toBe(true);
  });

  test("moves while any voice speaks, until all have stopped", () => {
    const heard: boolean[] = [];
    const stop = onNivaSpeaking((speaking) => heard.push(speaking));
    setNivaSpeaking("aloud", true);
    setNivaSpeaking("call", true);
    setNivaSpeaking("aloud", false);
    expect(isNivaSpeaking()).toBe(true);
    setNivaSpeaking("call", false);
    expect(isNivaSpeaking()).toBe(false);
    stop();
    setNivaSpeaking("aloud", true);
    setNivaSpeaking("aloud", false);
    expect(heard).toEqual([true, false]);
  });
});
