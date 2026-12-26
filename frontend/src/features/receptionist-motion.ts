/**
 * How Niva moves, as rotations of the model's normalized humanoid bones (VRM): the same numbers for every VRM
 * model, in radians, with the model facing the visitor and her arms out to the sides (the T-pose models are made
 * in). Written here, not taken from animation files: a wave with the right hand, looking at the pointer, breathing, a slow
 * shift of weight from one leg to the other and a small sway of the head. No three.js, so it is tested on its own.
 */

export type Rotation = { x: number; y: number; z: number };

export const BONES = [
  "hips",
  "spine",
  "chest",
  "upperChest",
  "neck",
  "head",
  "leftShoulder",
  "rightShoulder",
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

/** A wave: the arm rises, the hand swings from side to side two and a half times, the arm sinks back. */
const RAISE_SECONDS = 0.7;
const SWING_SECONDS = 1.5;
const LOWER_SECONDS = 0.8;
export const WAVE_SECONDS = RAISE_SECONDS + SWING_SECONDS + LOWER_SECONDS;
const SWINGS = 2.5;

/** How much each finger curls, against the others. */
const CURL = { Index: 0.8, Middle: 1, Ring: 1.15, Little: 1.3 };

const zero = (): Rotation => ({ x: 0, y: 0, z: 0 });

/**
 * Standing at ease: the arms hang down along her sides from relaxed shoulders, a little in front of the body, the
 * elbows slightly bent and the hands beside her thighs. In the T-pose the palms face down, so on hanging arms they
 * face inward, to the body.
 */
const REST: Partial<Record<Bone, Rotation>> = {
  leftShoulder: { x: 0, y: 0, z: -0.04 },
  rightShoulder: { x: 0, y: 0, z: 0.04 },
  leftUpperArm: { x: 0, y: -0.05, z: -1.32 },
  rightUpperArm: { x: 0, y: 0.05, z: 1.32 },
  leftLowerArm: { x: 0, y: -0.35, z: -0.08 },
  rightLowerArm: { x: 0, y: 0.35, z: 0.08 },
  leftHand: { x: 0, y: 0, z: 0 },
  rightHand: { x: 0, y: 0, z: 0 },
};

/**
 * Her right hand (on the visitor's left) raised beside her head: the upper arm out to the side, below the shoulder
 * and a little forward, the forearm straight up from the elbow, turned (x, before the bend: see
 * LOWER_ARM_ORDER) so that the palm faces the visitor.
 */
const WAVE_UPPER: Rotation = { x: 0, y: 0.5, z: 0.93 };
const WAVE_LOWER: Rotation = { x: 1.4, y: 0, z: -2.5 };
/** How far the forearm swings to each side; the wrist adds almost as much. */
const SWING = 0.165;

/**
 * Euler order for the lower arms: the turn of the forearm (x) comes first, then the bend at the elbow (z), so the
 * elbow bends the same way whether or not the forearm is turned.
 */
export const LOWER_ARM_ORDER = "ZYX";

const smooth = (t: number) => t * t * (3 - 2 * t);

/** How far the arm is raised, 0 to 1, at `age` seconds into a wave: up, staying up for the swings, down. */
export function waveWeight(age: number | null): number {
  if (age === null || age <= 0 || age >= WAVE_SECONDS) {
    return 0;
  }
  if (age < RAISE_SECONDS) {
    return smooth(age / RAISE_SECONDS);
  }
  if (age > RAISE_SECONDS + SWING_SECONDS) {
    return smooth((WAVE_SECONDS - age) / LOWER_SECONDS);
  }
  return 1;
}

/** Where the hand is in its swing, -1 to 1: it starts and ends in the middle, and gently, while the arm is up. */
export function waveSwing(age: number | null): number {
  const t = age === null ? 0 : (age - RAISE_SECONDS) / SWING_SECONDS;
  if (t <= 0 || t >= 1) {
    return 0;
  }
  const ease = smooth(Math.min(1, t / 0.2, (1 - t) / 0.2));
  return Math.sin(t * SWINGS * 2 * Math.PI) * ease;
}

/** Where she looks, in radians from straight ahead: x down, y to the visitor's right. */
export type Gaze = { x: number; y: number };

export const AHEAD: Gaze = { x: 0, y: 0 };
/** As far as people turn to look at something without effort. */
const FURTHEST: Gaze = { x: 0.32, y: 0.62 };

/** The look towards a point on the page, `dx` and `dy` pixels from her face; `reach` pixels away is as far as she turns. */
export function gazeTowards(dx: number, dy: number, reach: number): Gaze {
  const turn = (distance: number, most: number) => Math.tanh((distance / Math.max(reach, 1)) * 1.4) * most;
  return { x: turn(dy, FURTHEST.x), y: turn(dx, FURTHEST.y) };
}

/** One step from one look to another: quick at first, then slower, and the same at every frame rate. */
export function follow(from: Gaze, to: Gaze, seconds: number): Gaze {
  const part = 1 - Math.exp(-seconds * 5);
  return { x: from.x + (to.x - from.x) * part, y: from.y + (to.y - from.y) * part };
}

/** Seconds until the next blink: people don't blink to a beat, and now and then twice in a row. `random` is 0 to 1. */
export const untilBlink = (random: number) => (random < 0.12 ? 0.25 : 2 + random * 4);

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
 * or null, and `gaze` where she looks. At time 0 without a wave this is the pose of the still image, so the model replaces it without a jump.
 */
export function poseAt(time: number, waveAge: number | null, talkAge: number | null, gaze: Gaze = AHEAD): Pose {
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
  // The head does most of a look, the neck and the upper body a little, as people's do. The eyes go first: see the scene.
  bones.chest.y = gaze.y * 0.08;
  bones.upperChest.y = gaze.y * 0.1;
  bones.neck.y = Math.sin(time * 0.45) * 0.015 + gaze.y * 0.27;
  bones.head.y = Math.sin(time * 0.45) * 0.03 + gaze.y * 0.55;
  bones.neck.x = gaze.x * 0.3;
  bones.head.x = gaze.x * 0.7;
  bones.head.z = Math.sin(time * 0.3) * 0.02 - weight * 0.01 + raised * 0.05 - gaze.y * 0.06; // a friendly tilt while waving

  // Fingers gently curled, as hands at rest are, the little finger most; the waving hand is almost open
  for (const bone of BONES) {
    const finger = /^(left|right)(Index|Middle|Ring|Little)(Proximal|Intermediate)$/.exec(bone);
    if (finger) {
      const curl = (finger[3] === "Proximal" ? 0.24 : 0.36) * CURL[finger[2] as keyof typeof CURL] * (finger[1] === "right" ? 1 - raised * 0.65 : 1);
      bones[bone].z = finger[1] === "left" ? -curl : curl;
    }
  }

  if (raised > 0) {
    const swing = waveSwing(waveAge) * SWING;
    bones.rightShoulder = mix(bones.rightShoulder, zero(), raised);
    bones.rightUpperArm = mix(bones.rightUpperArm, WAVE_UPPER, raised);
    bones.rightLowerArm = mix(bones.rightLowerArm, { ...WAVE_LOWER, z: WAVE_LOWER.z + swing }, raised);
    bones.rightHand = mix(bones.rightHand, { x: 0, y: 0, z: swing * 0.9 }, raised);
  }

  return { bones, hipsShift: weight * 0.012, happy: 0.15 + 0.35 * raised, aa: mouth(talkAge) };
}
