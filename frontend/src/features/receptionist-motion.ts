/**
 * How Niva moves, as rotations of the model's normalized humanoid bones (VRM): the same numbers for every VRM
 * model, in radians, with the model facing the visitor and her arms out to the sides (the T-pose models are made
 * in). Written here, not taken from animation files: a wave with the right hand, then breathing, a slow shift
 * of weight from one leg to the other and a small sway of the head. No three.js, so it is tested on its own.
 */

export type Rotation = { x: number; y: number; z: number };

export const BONES = [
  "hips",
  "spine",
  "chest",
  "upperChest",
  "neck",
  "head",
  "leftUpperArm",
  "leftLowerArm",
  "leftHand",
  "rightUpperArm",
  "rightLowerArm",
  "rightHand",
  "leftUpperLeg",
  "rightUpperLeg",
  ...(["Index", "Middle", "Ring", "Little"] as const).flatMap(
    (finger) => [`left${finger}Proximal`, `left${finger}Intermediate`, `right${finger}Proximal`, `right${finger}Intermediate`] as const,
  ),
] as const;

export type Bone = (typeof BONES)[number];

export type Pose = {
  bones: Record<Bone, Rotation>;
  /** Sideways, in metres: the hips follow the weight onto one leg. */
  hipsShift: number;
  /** 0 to 1, the VRM expressions of the same name. */
  happy: number;
  aa: number;
};

/** From the first lift of the arm to its return: about three waves of the hand. */
export const WAVE_SECONDS = 2.8;
const RAISE_SECONDS = 0.55;
const WAVES_PER_SECOND = 1.7;

const zero = (): Rotation => ({ x: 0, y: 0, z: 0 });

/** Arms relaxed at her sides, a little in front of the body, elbows slightly bent. */
const REST: Partial<Record<Bone, Rotation>> = {
  leftUpperArm: { x: 0, y: -0.12, z: -1.2 },
  rightUpperArm: { x: 0, y: 0.12, z: 1.2 },
  leftLowerArm: { x: 0, y: -0.25, z: -0.1 },
  rightLowerArm: { x: 0, y: 0.25, z: 0.1 },
  leftHand: { x: 0, y: 0, z: -0.1 },
  rightHand: { x: 0, y: 0, z: 0.1 },
};

/**
 * The right hand raised beside her head, palm to the visitor: the upper arm out and a little forward, the forearm
 * up and turned (x, before the bend: see LOWER_ARM_ORDER). The hand swings from the elbow.
 */
const WAVE_UPPER: Rotation = { x: 0, y: 0.5, z: 0.95 };
const WAVE_LOWER: Rotation = { x: 1.4, y: 0, z: -2.35 };
const SWING = 0.32;

/**
 * Euler order for the lower arms: the turn of the forearm (x) comes first, then the bend at the elbow (z), so the
 * elbow bends the same way whether or not the forearm is turned.
 */
export const LOWER_ARM_ORDER = "ZYX";

const smooth = (t: number) => t * t * (3 - 2 * t);

/** How far the arm is raised, 0 to 1, at `age` seconds into a wave: up, three waves, down. */
export function waveWeight(age: number | null): number {
  if (age === null || age <= 0 || age >= WAVE_SECONDS) {
    return 0;
  }
  if (age < RAISE_SECONDS) {
    return smooth(age / RAISE_SECONDS);
  }
  if (age > WAVE_SECONDS - RAISE_SECONDS) {
    return smooth((WAVE_SECONDS - age) / RAISE_SECONDS);
  }
  return 1;
}

const mix = (from: Rotation, to: Rotation, weight: number): Rotation => ({
  x: from.x + (to.x - from.x) * weight,
  y: from.y + (to.y - from.y) * weight,
  z: from.z + (to.z - from.z) * weight,
});

/** Syllables: an open-close rhythm that varies, not a steady flap. */
function mouth(talkAge: number | null): number {
  if (talkAge === null || talkAge < 0) {
    return 0;
  }
  return Math.max(0, Math.sin(talkAge * 11) * (0.55 + 0.25 * Math.sin(talkAge * 2.3)));
}

/**
 * Niva's pose at `time` seconds. `waveAge` and `talkAge` are the seconds since the wave or the speaking began,
 * or null. At time 0 without a wave this is the pose of the still image, so the model replaces it without a jump.
 */
export function poseAt(time: number, waveAge: number | null, talkAge: number | null): Pose {
  const bones = Object.fromEntries(BONES.map((bone) => [bone, { ...(REST[bone] ?? zero()) }])) as Record<Bone, Rotation>;
  const breath = Math.sin(time * 1.3);
  const weight = Math.sin(time * 0.7); // onto one leg and back, about every nine seconds
  const raised = waveWeight(waveAge);

  bones.hips.z = weight * 0.025;
  bones.spine.z = -weight * 0.02; // the upper body stays upright over the hips
  bones.leftUpperLeg.z = -weight * 0.025; // the legs stay where they stand
  bones.rightUpperLeg.z = -weight * 0.025;
  bones.chest.x = breath * 0.012;
  bones.upperChest.x = breath * 0.01;
  bones.neck.y = Math.sin(time * 0.45) * 0.015;
  bones.head.y = Math.sin(time * 0.45) * 0.03;
  bones.head.z = Math.sin(time * 0.3) * 0.02 - weight * 0.01 + raised * 0.06; // a friendly tilt while waving

  // Fingers gently curled, as hands at rest are; the waving hand opens
  for (const bone of BONES) {
    const finger = /^(left|right)(Index|Middle|Ring|Little)(Proximal|Intermediate)$/.exec(bone);
    if (finger) {
      const curl = (finger[3] === "Proximal" ? 0.25 : 0.35) * (finger[1] === "right" ? 1 - raised : 1);
      bones[bone].z = finger[1] === "left" ? -curl : curl;
    }
  }

  if (raised > 0) {
    const swing = Math.sin((waveAge! - RAISE_SECONDS) * WAVES_PER_SECOND * 2 * Math.PI) * SWING;
    bones.rightUpperArm = mix(bones.rightUpperArm, WAVE_UPPER, raised);
    bones.rightLowerArm = mix(bones.rightLowerArm, { ...WAVE_LOWER, z: WAVE_LOWER.z + swing * raised }, raised);
    bones.rightHand = mix(bones.rightHand, { x: 0, y: 0, z: swing * 0.4 }, raised);
  }

  return { bones, hipsShift: weight * 0.012, happy: 0.15 + 0.35 * raised, aa: mouth(talkAge) };
}
