# Lens Builder (Lens Studio plugin)

A one-lens test. It takes one transparent sticker and builds a finished, saved lens project: sticker placed, name, icon and preview video set. It does not publish and does not add tags.

Written for Lens Studio 5.26 on Windows. It uses only Lens Studio's own plugin functions and never goes online.

## Install

1. Copy the `plugin` folder to `D:\LensPlugins\Lens Builder 3`, so that `module.json` is at `D:\LensPlugins\Lens Builder 3\module.json`.
2. In Lens Studio, open **Preferences > Plugins** and click **+ Add New Location**.
3. Select `D:\LensPlugins`, the folder **above** the one with `module.json`.
4. Tick **Lens Builder 3** under Installed Plugins and allow file access if asked.
5. Open **Window > Lens Builder 3**.

After replacing the plugin files, restart Lens Studio.

## Run the test

1. Open a finished sticker lens as the template. It must contain exactly one "Sticker On Screen".
2. Choose a transparent PNG sticker, a preview photo and a folder to save in, then type a lens name.
3. Click **Build lens** and wait for **DONE** or **NOT READY**.

If the video cannot be recorded automatically, record 3 to 10 seconds in Lens Studio's own Preview panel, save it, and click **Use a video I recorded** to finish the lens.

The template is never changed. Each lens gets its own new folder, with `report.json`, `preview.png`, `preview.mp4` and `icon.png` inside `Lens Builder`.

## How placement works

The plugin finds the visible part of the sticker, makes it 60% of the screen width and sits it in the bottom right corner. Tall stickers are made smaller so they stay below the face. Width and height always use the same scale, so nothing is stretched. The values are in `STYLE` in `plugin/lib/sticker.js`.

## Checks

A lens is **DONE** only if all of these pass, read back from the saved files:

- the sticker is a real cut-out, at least 300 pixels and at most 2048
- the position and size are correct, not stretched and not covering the face
- the name, icon and preview video are the new ones
- the video is 9:16, at least 720 x 1280, 3 to 10 seconds, H.264 and under 32 MB

## Tests

`npm test` runs the logic and a full build against a stand-in for Lens Studio (Node 22.15 or newer). It cannot prove how the real editor behaves; the test above does that.
