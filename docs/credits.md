# Credits

Art, models and libraries in Niva that someone else made, or that need a licence to be used. Add a line here
before adding any of them.

## The receptionist on the entrance page

| What | File | Source | Licence |
|---|---|---|---|
| Niva at the reception desk, as a drawing (shown until a 3D model is added, and on slow phones, without WebGL or with reduced motion) | `frontend/public/avatar/niva-receptionist.svg` | Drawn for Niva, no third-party art | Same as this repository |
| 3D model of Niva (VRM) | none yet | **TODO** | **TODO** |

**TODO: adding the 3D model.** No model is in the repository. Use only a VRM model whose licence is known and
allows this use: a hospital's public website, possibly commercial, with changes such as a headset. VRM files
carry their own terms (the "VRoid Hub" or VRM metadata conditions: avatar use, commercial use, redistribution,
modification). Check them as well as the licence of the page you got it from. Then:

1. Put the file in `frontend/public/avatar/`, for example `niva.vrm`.
2. Fill in the table above: name of the model, author, link to where it was published, licence and its
   conditions, and what was changed.
3. Set `RECEPTIONIST_MODEL` in `frontend/src/features/receptionist-model.ts` to `"/avatar/niva.vrm"`.
4. Allow `blob:` in `img-src` and `connect-src` in `frontend/src/proxy.ts`. three.js hands the model's
   textures to the browser as `blob:` URLs, which the content security policy blocks today. Loosening it is a
   security decision; until it is made, the model fails to load and the drawing stays.

## Libraries with their own licence notices

| Library | Used for | Licence |
|---|---|---|
| [three.js](https://github.com/mrdoob/three.js) 0.188.0 | Drawing the 3D receptionist | MIT |
| [@pixiv/three-vrm](https://github.com/pixiv/three-vrm) 3.7.0 | Loading VRM models into three.js | MIT |
| [Anek](https://github.com/EkType/Anek) Latin, Devanagari and Kannada, through Fontsource | All text | SIL Open Font License 1.1 |

Both 3D libraries are installed from npm with exact versions, never loaded from a CDN. They are downloaded
only when the page shows the 3D model.
