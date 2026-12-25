import { VRMLoaderPlugin, VRMUtils, type VRM } from "@pixiv/three-vrm";
import {
  AmbientLight,
  DirectionalLight,
  type Object3D,
  PerspectiveCamera,
  Scene,
  SRGBColorSpace,
  Texture,
  Timer,
  Vector3,
  WebGLRenderer,
  type Loader,
} from "three";
import { GLTFLoader, type GLTFLoaderPlugin, type GLTFParser } from "three/examples/jsm/loaders/GLTFLoader.js";

import { BONES, LOWER_ARM_ORDER, poseAt, WAVE_SECONDS, type Bone } from "@/features/receptionist-motion";

const FIELD_OF_VIEW = 24; // degrees
/** Above the head bone: the top of the hair. Below the knees: where the picture ends. In metres. */
const ABOVE_HEAD = 0.2;
const BELOW_KNEES = 0.2;

export type ReceptionistScene = {
  /** The mouth moves as if speaking while this is on. */
  setTalking(talking: boolean): void;
  /** One wave of the right hand; returns how long it lasts, in milliseconds. */
  wave(): number;
  /** Stops drawing and frees every WebGL resource. */
  stop(): void;
};

/**
 * Draws Niva, the receptionist, from her head to below the knees: breathing, blinking, shifting her weight, eyes
 * on the visitor, waving when asked (see receptionist-motion.ts) and the mouth moving while she speaks. No headset:
 * her hair covers the ears, and a simple one looked wrong. Loaded on its own (see receptionist-model.ts), so
 * three.js is not in the page's code.
 *
 * Resolves once the first frame is drawn, so the still image can be swapped for it without a jump.
 */
export async function startReceptionist(canvas: HTMLCanvasElement, modelUrl: string): Promise<ReceptionistScene> {
  const renderer = new WebGLRenderer({ canvas, alpha: true, antialias: true, powerPreference: "low-power" });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
  renderer.outputColorSpace = SRGBColorSpace;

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
  scene.add(new AmbientLight(0xffffff, 1.6));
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

  const pose = (time: number, waveAge: number | null, talkAge: number | null) => {
    const next = poseAt(time, waveAge, talkAge);
    for (const [bone, node] of nodes) {
      const rotation = next.bones[bone];
      node.rotation.set(rotation.x, rotation.y, rotation.z, node.rotation.order);
    }
    hips?.position.set(hipsRest.x + next.hipsShift, hipsRest.y, hipsRest.z);
    vrm.expressionManager?.setValue("happy", next.happy);
    vrm.expressionManager?.setValue("aa", next.aa);
  };
  pose(0, null, null);
  vrm.update(0);

  // Framed from her own measurements: from the top of the hair to below the knees, centred
  const top = (humanoid.getNormalizedBoneNode("head")?.getWorldPosition(new Vector3()).y ?? 1.4) + ABOVE_HEAD;
  const knees = humanoid.getNormalizedBoneNode("leftLowerLeg")?.getWorldPosition(new Vector3()).y ?? 0.45;
  const bottom = knees - BELOW_KNEES;
  const viewHeight = top - bottom;
  const centre = new Vector3(0, (top + bottom) / 2, 0);

  const camera = new PerspectiveCamera(FIELD_OF_VIEW, 1, 0.1, 20);
  const distance = viewHeight / 2 / Math.tan((FIELD_OF_VIEW / 2) * (Math.PI / 180));
  camera.position.set(centre.x, centre.y, centre.z + distance);
  camera.lookAt(centre);
  if (vrm.lookAt) {
    vrm.lookAt.target = camera; // her eyes follow the visitor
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
  let frame = 0;

  const draw = () => {
    timer.update();
    const delta = Math.min(timer.getDelta(), 0.1);
    time += delta;
    pose(time, wavingSince === null ? null : time - wavingSince, talkingSince === null ? null : time - talkingSince);
    const expressions = vrm.expressionManager;
    if (expressions) {
      const sinceBlink = time - nextBlink;
      expressions.setValue("blink", sinceBlink > 0 && sinceBlink < 0.16 ? Math.sin((sinceBlink / 0.16) * Math.PI) : 0);
      if (sinceBlink >= 0.16) {
        nextBlink = time + 3 + Math.random() * 2.5;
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
      VRMUtils.deepDispose(vrm.scene);
      renderer.renderLists.dispose();
      renderer.dispose();
    },
  };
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
