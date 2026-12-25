import { VRMLoaderPlugin, VRMUtils, type VRM } from "@pixiv/three-vrm";
import {
  AmbientLight,
  DirectionalLight,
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

/** The visible height of the picture, in metres: head and shoulders. */
const VIEW_HEIGHT = 0.5;
const FIELD_OF_VIEW = 24; // degrees

export type ReceptionistScene = {
  /** The mouth moves as if speaking while this is on. */
  setTalking(talking: boolean): void;
  /** Stops drawing and frees every WebGL resource. */
  stop(): void;
};

/**
 * Draws Niva, the receptionist, head and shoulders: breathing, blinking, eyes on the visitor, and the mouth
 * moving while she greets. No headset: her hair covers the ears, and a simple one looked wrong.
 * Loaded on its own (see receptionist-model.ts), so three.js is not in the page's code.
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

  // Arms down, from the T-pose models are made in
  const humanoid = vrm.humanoid;
  humanoid.getNormalizedBoneNode("leftUpperArm")?.rotation.set(0, 0, -1.25);
  humanoid.getNormalizedBoneNode("rightUpperArm")?.rotation.set(0, 0, 1.25);
  humanoid.getNormalizedBoneNode("leftLowerArm")?.rotation.set(0, 0, -0.15);
  humanoid.getNormalizedBoneNode("rightLowerArm")?.rotation.set(0, 0, 0.15);
  vrm.update(0);

  const head = humanoid.getNormalizedBoneNode("head");
  const chest = humanoid.getNormalizedBoneNode("upperChest") ?? humanoid.getNormalizedBoneNode("chest");
  const headCentre = (head?.getWorldPosition(new Vector3()) ?? new Vector3(0, 1.4, 0)).add(new Vector3(0, 0.06, 0));

  const camera = new PerspectiveCamera(FIELD_OF_VIEW, 1, 0.1, 10);
  const distance = VIEW_HEIGHT / 2 / Math.tan((FIELD_OF_VIEW / 2) * (Math.PI / 180));
  const aim = headCentre.clone().add(new Vector3(0, -0.11, 0)); // head in the upper part, shoulders below
  camera.position.set(aim.x, aim.y + 0.02, aim.z + distance);
  camera.lookAt(aim);
  if (vrm.lookAt) {
    vrm.lookAt.target = camera; // her eyes follow the visitor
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
  let talkingSince: number | null = null;
  let nextBlink = 2 + Math.random() * 2;
  let frame = 0;

  const draw = () => {
    timer.update();
    const delta = Math.min(timer.getDelta(), 0.1);
    const time = timer.getElapsed();
    if (chest) {
      chest.rotation.x = Math.sin(time * 1.3) * 0.015; // breathing
    }
    if (head) {
      head.rotation.y = Math.sin(time * 0.45) * 0.035;
      head.rotation.z = Math.sin(time * 0.3) * 0.02;
    }
    const expressions = vrm.expressionManager;
    if (expressions) {
      const sinceBlink = time - nextBlink;
      expressions.setValue("blink", sinceBlink > 0 && sinceBlink < 0.16 ? Math.sin((sinceBlink / 0.16) * Math.PI) : 0);
      if (sinceBlink >= 0.16) {
        nextBlink = time + 3 + Math.random() * 2.5;
      }
      // Syllables: an open-close rhythm that varies, not a steady flap
      const speaking = talkingSince === null ? 0 : Math.max(0, Math.sin((time - talkingSince) * 11) * (0.55 + 0.25 * Math.sin((time - talkingSince) * 2.3)));
      expressions.setValue("aa", speaking);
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
      talkingSince = talking ? timer.getElapsed() : null;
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
