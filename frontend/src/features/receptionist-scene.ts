import { VRMLoaderPlugin, VRMUtils, type VRM } from "@pixiv/three-vrm";
import {
  AmbientLight,
  CatmullRomCurve3,
  Color,
  CylinderGeometry,
  DirectionalLight,
  Group,
  type Material,
  Mesh,
  MeshStandardMaterial,
  NeutralToneMapping,
  Object3D,
  PerspectiveCamera,
  Scene,
  SphereGeometry,
  SRGBColorSpace,
  Texture,
  Timer,
  TorusGeometry,
  TubeGeometry,
  Vector3,
  WebGLRenderer,
  type Loader,
} from "three";
import { GLTFLoader, type GLTFLoaderPlugin, type GLTFParser } from "three/examples/jsm/loaders/GLTFLoader.js";

import { AHEAD, BONES, follow, type Gaze, gazeTowards, LOWER_ARM_ORDER, poseAt, untilBlink, WAVE_SECONDS, type Bone } from "@/features/receptionist-motion";

const FIELD_OF_VIEW = 24; // degrees
/** Above the head bone: the top of the hair. Below the hips: where the picture ends, still on her top. In metres. */
const HAIR = 0.2;
const BELOW_HIPS = 0.045;
/** The room above her hair, as a part of the picture's height. */
const HEADROOM = 0.14;
/** Seconds without a movement of the pointer, or after a tap, until she looks at the visitor again. */
const LOOK_AWAY_SECONDS = 4;
const TAP_SECONDS = 2.5;

/** Her top in hospital blue, light and shaded. A tint of the model's own white cloth: the model file stays as it is. */
const TOP_MATERIAL = /^Tops_/;
const TOP_LIGHT = new Color(0x6f9ae0);
const TOP_SHADE = new Color(0x3f7fd0);

export type ReceptionistScene = {
  /** The mouth moves as if speaking while this is on. */
  setTalking(talking: boolean): void;
  /** One wave of the right hand; returns how long it lasts, in milliseconds. */
  wave(): number;
  /** Stops drawing and frees every WebGL resource. */
  stop(): void;
};

/**
 * Draws Niva, the receptionist, from the waist up: breathing, blinking, shifting her weight, looking towards the
 * pointer and otherwise at the visitor, waving when asked (see receptionist-motion.ts) and the mouth moving while
 * she speaks. Loaded on its own (see receptionist-model.ts), so three.js is not in the page's code.
 *
 * Resolves once the first frame is drawn, so the still image can be swapped for it without a jump.
 */
export async function startReceptionist(canvas: HTMLCanvasElement, modelUrl: string): Promise<ReceptionistScene> {
  const renderer = new WebGLRenderer({ canvas, alpha: true, antialias: true, powerPreference: "low-power" });
  let sharpness = Math.min(window.devicePixelRatio, 2);
  renderer.setPixelRatio(sharpness);
  renderer.outputColorSpace = SRGBColorSpace;
  renderer.toneMapping = NeutralToneMapping; // keeps the drawn colours; only the brightest are held back

  let vrm: VRM;
  try {
    const loader = new GLTFLoader();
    loader.register((parser) => new DecodeWithoutUrls(parser));
    loader.register((parser) => new VRMLoaderPlugin(parser));
    const gltf = await loader.loadAsync(modelUrl);
    const loaded = gltf.userData.vrm as VRM | undefined;
    if (!loaded) {
      throw new Error("The model is not a VRM model");
    }
    vrm = loaded;
    VRMUtils.removeUnnecessaryVertices(gltf.scene);
    VRMUtils.combineSkeletons(gltf.scene);
    VRMUtils.rotateVRM0(vrm); // older models face away from the camera
  } catch (error) {
    renderer.dispose();
    throw error;
  }

  const scene = new Scene();
  scene.add(vrm.scene);
  dress(vrm);
  sharpenTextures(vrm.scene, renderer.capabilities.getMaxAnisotropy());
  const headset = makeHeadset();
  vrm.humanoid.getNormalizedBoneNode("head")?.add(headset); // its axes are the model's own, unlike the raw bone's
  // A soft key light from the upper right, a weaker one from the other side, and light from everywhere: no hard shadows
  scene.add(new AmbientLight(0xffffff, 1.6));
  const fill = new DirectionalLight(0xe6f4ff, 0.5);
  fill.position.set(-1.4, 0.8, 1.6);
  scene.add(fill);
  const sun = new DirectionalLight(0xfff3e6, 1.4);
  sun.position.set(0.6, 1.6, 1.6);
  scene.add(sun);

  const humanoid = vrm.humanoid;
  const nodes = new Map<Bone, Object3D>();
  for (const bone of BONES) {
    const node = humanoid.getNormalizedBoneNode(bone);
    if (node) {
      if (bone === "leftLowerArm" || bone === "rightLowerArm") {
        node.rotation.order = LOWER_ARM_ORDER;
      }
      nodes.set(bone, node);
    }
  }
  const hips = nodes.get("hips");
  const hipsRest = hips?.position.clone() ?? new Vector3();

  const pose = (time: number, waveAge: number | null, talkAge: number | null, gaze: Gaze) => {
    const next = poseAt(time, waveAge, talkAge, gaze);
    for (const [bone, node] of nodes) {
      const rotation = next.bones[bone];
      node.rotation.set(rotation.x, rotation.y, rotation.z, node.rotation.order);
    }
    hips?.position.set(hipsRest.x + next.hipsShift, hipsRest.y, hipsRest.z);
    vrm.expressionManager?.setValue("happy", next.happy);
    vrm.expressionManager?.setValue("aa", next.aa);
  };
  pose(0, null, null, AHEAD);
  vrm.update(0);

  // Framed from her own measurements: from above her hair to just below the hips, where her top ends lower still, so no legs at any size
  const head = humanoid.getNormalizedBoneNode("head")?.getWorldPosition(new Vector3()) ?? new Vector3(0, 1.4, 0);
  const bottom = hipsRest.y - BELOW_HIPS;
  const viewHeight = (head.y + HAIR - bottom) / (1 - HEADROOM);
  const centre = new Vector3(0, bottom + viewHeight / 2, 0);

  const camera = new PerspectiveCamera(FIELD_OF_VIEW, 1, 0.1, 20);
  const distance = viewHeight / 2 / Math.tan((FIELD_OF_VIEW / 2) * (Math.PI / 180));
  camera.position.set(centre.x, centre.y, centre.z + distance);
  camera.lookAt(centre);
  // Her eyes look at this point: at the visitor, or where the pointer is
  const eyesOn = new Object3D();
  scene.add(eyesOn);
  const look = (gaze: Gaze) => {
    // Further than the head turns: the eyes lead
    eyesOn.position.set(head.x + Math.tan(gaze.y * 1.7) * distance, head.y + (camera.position.y - head.y) * 0.3 - Math.tan(gaze.x * 1.7) * distance, distance);
  };
  look(AHEAD);
  if (vrm.lookAt) {
    vrm.lookAt.target = eyesOn;
  }
  // Let the hair and the sleeves fall from the T-pose before the first frame: a second of updates, nothing drawn
  for (let step = 0; step < 60; step++) {
    vrm.update(1 / 60);
  }

  const resize = () => {
    const width = canvas.clientWidth;
    const height = canvas.clientHeight;
    renderer.setSize(width, height, false);
    camera.aspect = width / Math.max(height, 1);
    camera.updateProjectionMatrix();
  };
  const resizing = new ResizeObserver(resize);
  resizing.observe(canvas);
  resize();

  // Where to look: towards the pointer anywhere on the page, or the last tap, and after a while at the visitor again
  let gaze: Gaze = AHEAD;
  let wanted: Gaze = AHEAD;
  let lookUntil = 0;
  const lookAtPointer = (event: PointerEvent) => {
    if (event.type === "pointermove" && event.pointerType === "touch") {
      return; // scrolling
    }
    const box = canvas.getBoundingClientRect();
    const faceX = box.left + box.width / 2;
    const faceY = box.top + box.height * 0.32;
    wanted = gazeTowards(event.clientX - faceX, event.clientY - faceY, Math.max(window.innerWidth, window.innerHeight) * 0.6);
    lookUntil = time + (event.pointerType === "touch" ? TAP_SECONDS : LOOK_AWAY_SECONDS);
  };
  window.addEventListener("pointermove", lookAtPointer, { passive: true });
  window.addEventListener("pointerdown", lookAtPointer, { passive: true });

  let onScreen = true;
  const visibility = new IntersectionObserver(([entry]) => {
    onScreen = entry?.isIntersecting ?? true;
  });
  visibility.observe(canvas);

  const timer = new Timer();
  // Her own clock: it moves on by each frame's step, at most a tenth of a second. A slow frame (the first ones
  // compile shaders) or a hidden tab doesn't skip a wave or a word; she carries on where she was.
  let time = 0;
  let talkingSince: number | null = null;
  let wavingSince: number | null = null;
  let nextBlink = 2 + Math.random() * 2;
  let slow = 0;
  let frame = 0;

  const draw = () => {
    timer.update();
    const elapsed = timer.getDelta();
    const delta = Math.min(elapsed, 0.1);
    time += delta;
    // A device that can't keep up gets fewer pixels before anything else. The first second doesn't count: shaders compile.
    if (time > 1 && elapsed < 0.5) {
      slow = Math.max(0, slow + (elapsed > 1 / 40 ? 1 : -1));
      if (slow > 30 && sharpness > 1) {
        slow = 0;
        sharpness = Math.max(1, sharpness - 0.5);
        renderer.setPixelRatio(sharpness);
        resize();
      }
    }
    gaze = follow(gaze, time < lookUntil ? wanted : AHEAD, delta);
    look(gaze);
    canvas.dataset.looking = Math.abs(gaze.y) < 0.08 ? "ahead" : gaze.y < 0 ? "left" : "right";
    pose(time, wavingSince === null ? null : time - wavingSince, talkingSince === null ? null : time - talkingSince, gaze);
    const expressions = vrm.expressionManager;
    if (expressions) {
      const sinceBlink = time - nextBlink;
      expressions.setValue("blink", sinceBlink > 0 && sinceBlink < 0.16 ? Math.sin((sinceBlink / 0.16) * Math.PI) : 0);
      if (sinceBlink >= 0.16) {
        nextBlink = time + untilBlink(Math.random());
      }
    }
    vrm.update(delta);
    renderer.render(scene, camera);
  };

  const loop = () => {
    frame = requestAnimationFrame(loop);
    if (onScreen) {
      draw();
    }
  };
  draw();
  frame = requestAnimationFrame(loop);

  return {
    setTalking(talking) {
      talkingSince = talking ? time : null;
    },
    wave() {
      wavingSince = time;
      return WAVE_SECONDS * 1000;
    },
    stop() {
      cancelAnimationFrame(frame);
      resizing.disconnect();
      visibility.disconnect();
      window.removeEventListener("pointermove", lookAtPointer);
      window.removeEventListener("pointerdown", lookAtPointer);
      VRMUtils.deepDispose(vrm.scene);
      renderer.renderLists.dispose();
      renderer.dispose();
    },
  };
}

/** Her white top in blue. MToon has a colour for the lit and one for the shaded side; the cloth's own drawing stays. */
function dress(vrm: VRM) {
  for (const material of materialsOf(vrm.scene)) {
    if (TOP_MATERIAL.test(material.name) && !(material as MToon).isOutline) {
      const cloth = material as MToon;
      cloth.color?.copy(TOP_LIGHT);
      cloth.shadeColorFactor?.copy(TOP_SHADE);
    }
  }
}

type MToon = Material & { isOutline?: boolean; color?: Color; shadeColorFactor?: Color };

function materialsOf(object: Object3D): Set<Material> {
  const found = new Set<Material>();
  object.traverse((node) => {
    const material = (node as Mesh).material as Material | Material[] | undefined;
    for (const one of Array.isArray(material) ? material : material ? [material] : []) {
      found.add(one);
    }
  });
  return found;
}

/** Textures stay sharp where the surface turns away from the camera. */
function sharpenTextures(object: Object3D, most: number) {
  for (const material of materialsOf(object)) {
    for (const value of Object.values(material)) {
      if (value instanceof Texture) {
        value.anisotropy = Math.min(8, most);
      }
    }
  }
}

/**
 * A simple headset, made here from basic shapes: a band over the hair, a cushion over her right ear, and a
 * microphone on a thin arm beside her mouth. In metres from the head bone; the model faces +z, her right is -x.
 */
function makeHeadset(): Group {
  const dark = new MeshStandardMaterial({ color: 0x14304a, roughness: 0.55, metalness: 0.1 });
  const headset = new Group();
  const band = new Mesh(new TorusGeometry(0.124, 0.006, 12, 64, Math.PI), dark);
  band.position.set(0, 0.066, -0.005);
  band.scale.set(1, 1.21, 1.7);
  const cup = new Mesh(new CylinderGeometry(0.034, 0.038, 0.03, 40), dark);
  cup.rotation.z = Math.PI / 2;
  cup.position.set(-0.124, 0.06, 0);
  const pad = new Mesh(new CylinderGeometry(0.02, 0.022, 0.016, 32), dark); // the other end of the band
  pad.rotation.z = Math.PI / 2;
  pad.position.set(0.124, 0.062, 0);
  const arm = new Mesh(
    new TubeGeometry(new CatmullRomCurve3([new Vector3(-0.13, 0.04, 0.014), new Vector3(-0.126, 0.008, 0.05), new Vector3(-0.088, -0.006, 0.092), new Vector3(-0.047, 0.004, 0.107)]), 32, 0.0032, 8),
    dark,
  );
  const microphone = new Mesh(new SphereGeometry(0.0095, 20, 16), dark);
  microphone.position.set(-0.045, 0.005, 0.108);
  headset.add(band, cup, pad, arm, microphone);
  return headset;
}

/**
 * Decodes the textures inside the model with createImageBitmap instead of a blob: URL. The page's content
 * security policy allows no blob: URLs, and this needs none, so the policy stays as it is.
 */
class DecodeWithoutUrls implements GLTFLoaderPlugin {
  readonly name = "NIVA_decode_without_urls";

  constructor(parser: GLTFParser) {
    const original = parser.loadImageSource.bind(parser);
    const decoded = new Map<number, Promise<Texture>>();
    parser.loadImageSource = (index: number, loader: Loader) => {
      const image = parser.json.images?.[index] as { bufferView?: number; mimeType?: string } | undefined;
      if (image?.bufferView === undefined || typeof createImageBitmap === "undefined") {
        return original(index, loader);
      }
      const known = decoded.get(index);
      if (known) {
        return known.then((texture) => texture.clone());
      }
      const texture = parser
        .getDependency("bufferView", image.bufferView)
        .then((data: ArrayBuffer) => createImageBitmap(new Blob([data], { type: image.mimeType }), { premultiplyAlpha: "none" }))
        .then((bitmap) => {
          const result = new Texture(bitmap);
          result.needsUpdate = true;
          result.userData.mimeType = image.mimeType;
          return result;
        });
      decoded.set(index, texture);
      return texture;
    };
  }
}
