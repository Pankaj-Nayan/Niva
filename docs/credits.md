# Credits

Art, models and libraries in Niva that someone else made, or that need a licence to be used. Add a line here
before adding any of them.

## The receptionist on the entrance page

| | |
|---|---|
| Model | **VRM1_Constraint_Twist_Sample** (VRM 1.0 sample model), version v1.0.1 |
| Author | pixiv Inc. ("(c) 2022 pixiv Inc." in the model) |
| Source | <https://github.com/pixiv/three-vrm/blob/dev/packages/three-vrm/examples/models/VRM1_Constraint_Twist_Sample.vrm>, from pixiv's own repository only |
| Licence | [VRM Public License 1.0](https://vrm.dev/licenses/1.0/) |
| Added | 2026-12-25 |
| Files | `frontend/public/avatar/niva.vrm` (the model), `frontend/public/avatar/niva-still.webp` (a still rendered from it) |

**Checked before use:** the model's own `VRMC_vrm` meta says authors `pixiv Inc.`, licenseUrl
`https://vrm.dev/licenses/1.0/`, commercialUsage `corporation`, modification `allowModificationRedistribution`,
allowRedistribution `true`, avatarPermission `everyone`, creditNotation `unnecessary` (credited here anyway).
The meta is unchanged in Niva's copy.

**Changed, as the licence allows:** the textures are compressed. The PNG textures became WebP
(`EXT_texture_webp`, which three.js reads): colour textures at quality 90, normal maps and the eyes lossless, so
the shading and the eyes are bit-exact. Every lossy texture is above 43 dB PSNR against its original, with no
visible difference in a side-by-side render. Model size 10.78 MB to 5.98 MB (textures 6.8 MB to 1.7 MB);
geometry, bones, expressions and meta are untouched.

**Changed while drawing, not in the file** (the licence allows modification): her white top is tinted hospital blue
through the material's own colours, and she wears a simple headset. The headset is not a downloaded model: it is
made of basic shapes in Niva's code (`receptionist-scene.ts`).

**The still** (`niva-still.webp`, 1060×1010, 36 KB) is the first frame of the same model as Niva draws it, from the
waist up in the blue top, at rest, with a transparent background. It is shown until the model is ready, and instead
of it with reduced motion, without WebGL, with Save-Data, on a slow connection or on a low-end phone.

**Her movements** (the wave, looking towards the pointer, breathing, shifting her weight, blinking, the mouth while
she speaks) are rotations of the model's own humanoid bones and expressions, written in Niva's code
(`receptionist-motion.ts`). No animation files are used.

The page draws the model with three.js; its textures are decoded with `createImageBitmap`, so the content
security policy did not need `blob:` URLs.

## Libraries with their own licence notices

| Library | Used for | Licence |
|---|---|---|
| [three.js](https://github.com/mrdoob/three.js) 0.188.0 | Drawing the 3D receptionist | MIT |
| [@pixiv/three-vrm](https://github.com/pixiv/three-vrm) 3.7.0 | Loading VRM models into three.js | MIT |
| [Onest](https://github.com/googlefonts/onest) 6.0.0 through Fontsource | Text | SIL Open Font License 1.1 |
| [Bricolage Grotesque](https://github.com/ateliertriay/bricolage) 6.0.0 through Fontsource | Headings and the word mark | SIL Open Font License 1.1 |
| [Noto Sans Kannada](https://github.com/notofonts/kannada) and [Noto Sans Devanagari](https://github.com/notofonts/devanagari) 6.0.0 through Fontsource | Text in Kannada and Hindi | SIL Open Font License 1.1 |

The fonts are pinned npm packages, served from Niva itself. Both 3D libraries are installed from npm with exact versions, never loaded from a CDN. They are downloaded
only when the page shows the 3D model, after the page is usable.
