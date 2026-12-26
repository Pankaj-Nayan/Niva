import { describe, expect, test } from "vitest";

import { AHEAD, BONES, follow, gazeTowards, poseAt, untilBlink, WAVE_SECONDS, waveSwing, waveWeight } from "@/features/receptionist-motion";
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
    const swings = Array.from({ length: 16 }, (_, step) => 0.7 + step * 0.1).map((age) => poseAt(1, age, null));
    for (const waving of swings) {
      expect(waving.bones.rightUpperArm.z).toBeLessThan(resting.bones.rightUpperArm.z); // up from her side
      expect(waving.bones.leftUpperArm).toEqual(resting.bones.leftUpperArm);
      expect(waving.happy).toBeGreaterThan(resting.happy);
    }
    // Elbow and wrist together: at least 25 degrees from one side to the other
    const hand = swings.map((pose) => pose.bones.rightLowerArm.z + pose.bones.rightHand.z);
    expect(Math.max(...hand) - Math.min(...hand)).toBeGreaterThan(0.44);
  });

  test("the hand swings two or three times, from the middle and back to it, without a jump", () => {
    const at = (step: number) => waveSwing((step / 300) * WAVE_SECONDS);
    const steps = Array.from({ length: 300 }, (_, step) => step + 1);
    const turns = steps.filter((step) => Math.abs(at(step)) > 0.5 && Math.abs(at(step)) > Math.abs(at(step - 1)) && Math.abs(at(step)) >= Math.abs(at(step + 1)));
    expect(turns.length).toBeGreaterThanOrEqual(4); // to one side and the other: two turns a swing
    expect(turns.length).toBeLessThanOrEqual(6);
    expect(at(0)).toBe(0);
    expect(at(300)).toBe(0);
    expect(Math.max(...steps.map((step) => Math.abs(at(step) - at(step - 1))))).toBeLessThan(0.15);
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
  });

  test("stands at ease: arms down along her sides, elbows slightly bent, fingers a little curled, the same on both sides", () => {
    const { bones } = poseAt(0, null, null);
    // From the T-pose, a quarter turn hangs the arm straight down; the shoulder helps. Within 15 degrees of that.
    const hanging = bones.rightShoulder.z + bones.rightUpperArm.z;
    expect(hanging).toBeGreaterThan(Math.PI / 2 - 0.26);
    expect(hanging).toBeLessThanOrEqual(Math.PI / 2); // not into her body
    expect(bones.rightLowerArm.y).toBeGreaterThan(0.2);
    expect(bones.rightLowerArm.y).toBeLessThan(0.6);
    // Palms inward: neither the arm nor the hand is turned about its own length
    expect([bones.rightUpperArm.x, bones.rightLowerArm.x, bones.rightHand.x]).toEqual([0, 0, 0]);
    for (const bone of ["Shoulder", "UpperArm", "LowerArm", "Hand", "IndexProximal", "LittleProximal"] as const) {
      expect(bones[`left${bone}`].y + bones[`right${bone}`].y).toBeCloseTo(0);
      expect(bones[`left${bone}`].z + bones[`right${bone}`].z).toBeCloseTo(0);
    }
    expect(bones.rightIndexProximal.z).toBeGreaterThan(0.1);
    expect(bones.rightLittleIntermediate.z).toBeLessThan(0.6);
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

describe("Niva's look", () => {
  test("goes towards the pointer, and never further than a head turns with ease", () => {
    expect(gazeTowards(0, 0, 800)).toEqual(AHEAD);
    expect(gazeTowards(300, 0, 800).y).toBeGreaterThan(0.1); // to the visitor's right
    expect(gazeTowards(-300, 0, 800).y).toBeLessThan(-0.1);
    expect(gazeTowards(0, 300, 800).x).toBeGreaterThan(0.05); // down
    const far = gazeTowards(1e6, -1e6, 800);
    expect(far.y).toBeLessThanOrEqual(0.62);
    expect(far.x).toBeGreaterThanOrEqual(-0.32);
  });

  test("eases there, the same at every frame rate", () => {
    const right = { x: 0, y: 0.6 };
    const one = follow(AHEAD, right, 0.1);
    expect(one.y).toBeGreaterThan(0);
    expect(one.y).toBeLessThan(0.6);
    const two = follow(follow(AHEAD, right, 0.05), right, 0.05);
    expect(two.y).toBeCloseTo(one.y, 6);
  });

  test("turns the head most and the body a little", () => {
    const { head, neck, upperChest } = poseAt(0, null, null, { x: 0, y: 0.6 }).bones;
    expect(head.y).toBeGreaterThan(neck.y);
    expect(neck.y).toBeGreaterThan(upperChest.y);
    expect(upperChest.y).toBeGreaterThan(0);
  });

  test("blinks at uneven moments", () => {
    const waits = [0, 0.3, 0.6, 0.99].map(untilBlink);
    expect(new Set(waits).size).toBe(4);
    expect(Math.max(...waits)).toBeLessThanOrEqual(6);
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
