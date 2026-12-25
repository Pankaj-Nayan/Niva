import { VRMLoaderPlugin, VRMUtils, type VRM } from "@pixiv/three-vrm";
import { AmbientLight, Clock, DirectionalLight, PerspectiveCamera, Scene, SRGBColorSpace, WebGLRenderer } from "three";
import { GLTFLoader } from "three/examples/jsm/loaders/GLTFLoader.js";

const BLINK_EVERY = 4; // seconds
const BLINK_LENGTH = 0.18;

/**
 * Draws the receptionist, head and shoulders, breathing and blinking. Loaded only when the page decides to
 * show 3D (see receptionist-model.ts), so three.js is not in the page's main code.
 *
 * @returns a function that stops drawing and frees the GPU memory
 */
export async function startReceptionist(canvas: HTMLCanvasElement, modelUrl: string): Promise<() => void> {
  const renderer = new WebGLRenderer({ canvas, alpha: true, antialias: true });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
  renderer.outputColorSpace = SRGBColorSpace;
  const scene = new Scene();
  const camera = new PerspectiveCamera(28, 1, 0.1, 20);
  camera.position.set(0, 1.4, 1.5);
  camera.lookAt(0, 1.32, 0);
  scene.add(new AmbientLight(0xffffff, 1.4));
  const sun = new DirectionalLight(0xfff4e8, 1.8);
  sun.position.set(1, 2, 2);
  scene.add(sun);

  let vrm: VRM | undefined;
  try {
    const loader = new GLTFLoader();
    loader.register((parser) => new VRMLoaderPlugin(parser));
    const gltf = await loader.loadAsync(modelUrl);
    vrm = gltf.userData.vrm as VRM | undefined;
    if (!vrm) {
      throw new Error("The model is not a VRM model");
    }
  } catch (error) {
    renderer.dispose();
    throw error;
  }
  VRMUtils.removeUnnecessaryVertices(vrm.scene);
  VRMUtils.rotateVRM0(vrm); // older models face the other way
  scene.add(vrm.scene);
  // Arms down instead of the T-pose models are made in
  vrm.humanoid.getNormalizedBoneNode("leftUpperArm")?.rotation.set(0, 0, -1.2);
  vrm.humanoid.getNormalizedBoneNode("rightUpperArm")?.rotation.set(0, 0, 1.2);
  const chest = vrm.humanoid.getNormalizedBoneNode("chest") ?? vrm.humanoid.getNormalizedBoneNode("spine");

  const resize = () => {
    const { clientWidth: width, clientHeight: height } = canvas;
    renderer.setSize(width, height, false);
    camera.aspect = width / Math.max(height, 1);
    camera.updateProjectionMatrix();
  };
  const observer = new ResizeObserver(resize);
  observer.observe(canvas);
  resize();

  const clock = new Clock();
  let frame = 0;
  const draw = () => {
    const delta = clock.getDelta();
    const time = clock.elapsedTime;
    if (chest) {
      chest.rotation.x = Math.sin(time * 1.4) * 0.02; // breathing
    }
    const sinceBlink = time % BLINK_EVERY;
    const blink = sinceBlink < BLINK_LENGTH ? Math.sin((sinceBlink / BLINK_LENGTH) * Math.PI) : 0;
    vrm.expressionManager?.setValue("blink", blink);
    vrm.update(delta);
    renderer.render(scene, camera);
    frame = requestAnimationFrame(draw);
  };
  draw();

  return () => {
    cancelAnimationFrame(frame);
    observer.disconnect();
    VRMUtils.deepDispose(vrm.scene);
    renderer.dispose();
  };
}
