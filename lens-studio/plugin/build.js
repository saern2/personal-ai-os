import { decodePng, encodePng } from './lib/png.js';
import { analyseSticker, makeIcon, placementProblems, placeSticker } from './lib/sticker.js';
import { readMp4, videoProblems } from './lib/video.js';
import { readMetaTexture, readProjectInfo, readSceneSticker } from './lib/saved.js';

const VIDEO_MS = 5000;
const wait = (ms) => new Promise((resolve) => setTimeout(() => resolve(undefined), ms));

function withTimeout(promise, ms, message) {
    return new Promise((resolve, reject) => {
        const timer = setTimeout(() => reject(new Error(message)), ms);
        promise.then(
            (v) => { clearTimeout(timer); resolve(v); },
            (e) => { clearTimeout(timer); reject(e); },
        );
    });
}

const join = (base, ...names) => names.reduce((p, n) => p.appended(new Editor.Path(n)), base);
const samePath = (a, b) => {
    const norm = (p) => p.toString().replace(/\\/g, '/').toLowerCase();
    return norm(a) === norm(b);
};
const near = (a, b) => a && b && Math.abs(a.x - b.x) < 0.0005 && Math.abs(a.y - b.y) < 0.0005;

const sameBytes = (a, b) => a.length === b.length && a.every((v, i) => v === b[i]);

/** Picks a new folder, so an existing lens is never overwritten. */
function newFolder(fs, parent, lensName) {
    const base = lensName.replace(/[^\p{L}\p{N} _-]/gu, '').trim().slice(0, 60) || 'Lens';
    for (let i = 1; i < 1000; i++) {
        const name = i === 1 ? base : `${base} ${i}`;
        const folder = join(parent, name);
        if (!fs.exists(folder)) return { folder, name };
    }
    throw new Error('Choose another folder to save in.');
}

/**
 * Saves a copy and makes sure the editor is now working on that copy, not the template.
 * @param {Editor.Model.IModel} model
 * @param {Editor.Path} target
 */
async function switchToCopy(model, target) {
    model.project.saveTo(target);
    for (let i = 0; i < 20; i++) {
        if (samePath(model.project.projectFile, target)) return;
        await wait(250);
    }
    model.openProject(target);
    for (let i = 0; i < 120; i++) {
        if (samePath(model.project.projectFile, target)) return;
        await wait(250);
    }
    throw new Error('Lens Studio did not switch to the new copy. Nothing was changed in your template.');
}

/**
 * The script's own inputs (texture, position...) are added at run time, hence "any".
 * @param {Editor.Model.Project} project
 * @returns {any}
 */
function findStickerComponent(project) {
    const found = project.scene.findComponents('ScriptComponent').filter((/** @type {any} */ c) => {
        const names = c.inputNames || [];
        return ['texture', 'position', 'scale', 'forceSafeArea'].every((n) => names.includes(n));
    });
    if (found.length !== 1) {
        throw new Error(found.length
            ? 'This project has more than one sticker. Open a template with exactly one.'
            : 'No "Sticker On Screen" was found. Open your finished lens project as the template first.');
    }
    return found[0];
}

/**
 * Records the preview using the chosen photo as the camera picture.
 * @param {Editor.PluginSystem} pluginSystem
 * @param {Editor.Path} photo
 * @param {Record<string, Editor.Path>} files
 */
async function recordPreview(pluginSystem, photo, files) {
    const [{ LensPreview, LensPreviewOptions }, { Input, StreamType, CameraView }] = await Promise.all([
        import('LensStudio:LensPreview'),
        import('LensStudio:Preview'),
    ]);
    const options = new LensPreviewOptions();
    options.tag = 'lens-builder';
    options.autoReload = true;
    const preview = new LensPreview(pluginSystem, options);
    try {
        const input = new Input();
        input.type = StreamType.Multimedia;
        input.sourcePath = photo;
        const config = preview.config;
        config.input = input;
        config.cameraView = CameraView.Front;
        preview.config = config;
        preview.setViewport(new Editor.Size(720, 1280));
        preview.muted = true;
        preview.refresh();

        let image = null;
        for (let i = 0; i < 20 && !image; i++) {
            await wait(1000);
            try { image = await preview.tryScreenshot(3000); } catch (e) { image = null; }
        }
        if (!image) {
            const why = preview.pauseReason && preview.pauseReason.message;
            throw new Error(`The lens preview did not start${why ? `: ${why}` : '.'}`);
        }
        await wait(2000); // let the photo and sticker finish loading
        (await withTimeout(preview.screenshot(), 15000, 'The preview screenshot took too long.')).save(files.shot);
        const video = await withTimeout(preview.recordVideo(VIDEO_MS), VIDEO_MS + 60000, 'Recording the preview video took too long.');
        video.save(files.video);
    } finally {
        preview.dispose();
    }
}

/**
 * Reads everything back from disk and compares it with what was asked for.
 * @param {typeof import('LensStudio:FileSystem')} fs
 * @param {Editor.Model.Project} project
 * @param {any} expected
 */
function checkSaved(fs, project, expected) {
    const problems = [];
    const info = readProjectInfo(fs.readFile(project.projectFile));
    if (info.lensName !== expected.name) problems.push(`The saved lens name is "${info.lensName}", not "${expected.name}".`);
    // Updated means a new fingerprint, or the same file again when a lens is rebuilt.
    const updated = (hash, old, file, ours) => {
        const saved = join(project.projectDirectory, file);
        return hash && (hash !== old || (fs.exists(saved) && fs.exists(ours) && sameBytes(fs.readBytes(saved), fs.readBytes(ours))));
    };
    if (!updated(info.iconHash, expected.before.iconHash, 'icon.png', expected.files.icon)) problems.push('The lens icon was not updated.');
    if (!updated(info.videoHash, expected.before.videoHash, 'preview.mp4', expected.files.video)) problems.push('The preview video was not updated.');

    const all = fs.readDir(project.assetsDirectory, { recursive: true }).map((p) => p.toString().replace(/\\/g, '/'));
    const readAsset = (match) => {
        const hit = all.find(match);
        return hit ? fs.readFile(join(project.assetsDirectory, hit)) : '';
    };
    const saved = readSceneSticker(readAsset((p) => p.endsWith('.scene')));
    const texture = readMetaTexture(readAsset((p) => p.split('/').pop() === `${expected.fileName}.meta`));
    if (!saved) return [...problems, 'The saved scene has no sticker.'];
    if (!texture || saved.texture !== texture) problems.push('The saved scene is not using the new sticker.');
    if (!near(saved.position, expected.place.position)) problems.push('The sticker position was not saved.');
    if (!near(saved.scale, expected.place.scale)) problems.push('The sticker size was not saved.');
    if (saved.forceSafeArea !== false) problems.push('Force Safe Area is still on, so Lens Studio may move the sticker.');
    return problems;
}

/**
 * Builds one finished lens from the open template.
 * @param {{ pluginSystem: Editor.PluginSystem, model: Editor.Model.IModel, fs: typeof import('LensStudio:FileSystem'), say: (text: string) => void }} studio
 * @param {{ sticker: Editor.Path, photo: Editor.Path, folder: Editor.Path, name: string }} job
 */
export async function buildLens({ pluginSystem, model, fs, say }, job) {
    const name = (job.name || '').trim();
    if (!job.sticker) throw new Error('Choose a sticker first.');
    if (!job.photo) throw new Error('Choose a preview photo first.');
    if (!job.folder) throw new Error('Choose where to save first.');
    if (!name) throw new Error('Type a lens name first.');
    if (!Editor.Model.MetaInfo.isLensNameValid(name)) throw new Error('Snapchat does not allow this lens name. Try a simpler one.');

    say('Checking the sticker...');
    const pixels = decodePng(fs.readBytes(job.sticker));
    const sticker = analyseSticker(pixels);
    const place = placeSticker(sticker);
    const bad = placementProblems(sticker, place.position, place.scale);
    if (bad.length) throw new Error(bad.join(' '));
    findStickerComponent(model.project); // fail before anything is written

    say('Making a copy of the template...');
    const { folder, name: folderName } = newFolder(fs, job.folder, name);
    fs.createDir(folder, { recursive: true });
    await switchToCopy(model, join(folder, `${folderName}.esproj`));
    const project = model.project;
    const before = readProjectInfo(fs.readFile(project.projectFile));

    say('Placing the sticker...');
    const component = findStickerComponent(project);
    const oldTexture = component.texture;
    const imported = await project.assetManager.importExternalFileAsync(job.sticker);
    if (Editor.isNull(imported.primary)) throw new Error('Lens Studio could not import the sticker.');
    component.texture = imported.primary;
    component.position = new vec2(place.position.x, place.position.y);
    component.scale = new vec2(place.scale.x, place.scale.y);
    component.rotation = 0;
    component.forceSafeArea = false;

    if (!Editor.isNull(oldTexture)) {
        // The previous sticker would only make the lens bigger.
        try {
            const meta = oldTexture.fileMeta;
            if (!meta.isPackedPackageItem) project.assetManager.remove(meta.assetTreePath);
        } catch (e) {
            say('Note: the old sticker image is still in the project.');
        }
    }

    say('Setting the name and icon...');
    const output = join(folder, 'Lens Builder');
    fs.createDir(output, { recursive: true });
    const files = { icon: join(output, 'icon.png'), video: join(output, 'preview.mp4'), shot: join(output, 'preview.png') };
    fs.writeFile(files.icon, encodePng(makeIcon(pixels, sticker.box)));
    project.metaInfo.lensName = name;
    project.metaInfo.setIcon(files.icon);
    project.save();

    say('Recording the preview video (about 10 seconds)...');
    const problems = [];
    let video = null;
    try {
        await recordPreview(pluginSystem, job.photo, files);
        video = readMp4(fs.readBytes(files.video));
        problems.push(...videoProblems(video));
        if (video.width) project.metaInfo.setVideoPreview(files.video);
    } catch (e) {
        problems.push(e && e.message ? e.message : String(e));
    }

    say('Saving and checking...');
    project.save();
    await wait(1500);
    problems.push(...checkSaved(fs, project, { name, before, place, files, fileName: imported.path.fileName.toString() }));

    const report = { ok: problems.length === 0, lens: name, problems, placement: place, visible_box: sticker.box, video };
    fs.writeFile(join(output, 'report.json'), JSON.stringify(report, null, 2));
    say(`Saved in: ${folder.toString()}`);
    return report;
}
