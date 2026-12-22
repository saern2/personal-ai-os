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
const message = (e) => (e && e.message ? e.message : String(e));
/** Short text for the log. Never fails, whatever Lens Studio returns. */
function describe(config) {
    try {
        const input = config.input || {};
        return `camera ${config.cameraView}, upscale ${config.upscale}, input ${input.type} ${input.sourcePath}, device ${JSON.stringify(config.device)}`;
    } catch (e) {
        return `unreadable (${message(e)})`;
    }
}
/** Lens Studio hands out a copy of the lens details, so changes must be stored back. */
function changeDetails(project, change) {
    const details = project.metaInfo;
    change(details);
    project.metaInfo = details;
}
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
 * Lens Studio can leave a preview call unanswered, so every call has a time limit
 * and the log says which step was reached.
 * @param {Editor.PluginSystem} pluginSystem
 * @param {Editor.Path} photo
 * @param {Record<string, Editor.Path>} files
 * @param {(text: string) => void} say
 * @param {string[]} log
 */
async function recordPreview(pluginSystem, photo, files, say, log) {
    const [{ LensPreview, LensPreviewOptions }, { Config, Input, StreamType, CameraView }] = await Promise.all([
        import('LensStudio:LensPreview'),
        import('LensStudio:Preview'),
    ]);
    const methods = [
        { label: 'method 1', viewport: true, fresh: false, photo: true },
        { label: 'method 2', viewport: false, fresh: true, photo: true },
        // Only shows whether recording works at all. Its video is not used in the lens.
        { label: 'test without your photo', viewport: false, fresh: false, photo: false },
    ];
    let testWorked = false;
    for (const method of methods) {
        say(`Recording the preview video (${method.label})...`);
        let preview = null;
        const note = (text) => log.push(`${method.label}: ${text}`);
        try {
            const options = new LensPreviewOptions();
            options.tag = 'lens-builder';
            options.autoReload = true;
            preview = new LensPreview(pluginSystem, options);
            const start = preview.config;
            note(`starting settings: ${describe(start)}`);
            if (method.photo) {
                const input = new Input();
                input.type = StreamType.Multimedia;
                input.sourcePath = photo;
                const config = method.fresh || !start ? new Config() : start;
                if (method.fresh && start && start.device) config.device = start.device;
                config.input = input;
                config.cameraView = CameraView.Front;
                if (method.fresh) config.upscale = 2; // the value in Snap's own example
                preview.config = config;
                note(`settings used: ${describe(preview.config)}`);
            }
            if (method.viewport) preview.setViewport(new Editor.Size(720, 1280));
            preview.muted = true;
            preview.refresh();
            preview.resume();
            await wait(3000);

            const paused = () => (preview.pauseReason ? ` (paused: ${preview.pauseReason.message})` : '');
            try {
                const image = await withTimeout(preview.tryScreenshot(6000), 8000, 'no answer');
                if (method.photo) image.save(files.shot);
                note(`screenshot ${image.width} x ${image.height}`);
            } catch (e) {
                note(`screenshot failed: ${message(e)}${paused()}`); // recording may still work
            }
            try {
                const video = await withTimeout(preview.recordVideo(VIDEO_MS), VIDEO_MS + 20000, 'no answer');
                video.save(method.photo ? files.video : files.test);
                note('video recorded');
                if (method.photo) return;
                testWorked = true;
            } catch (e) {
                note(`video failed: ${message(e)}${paused()}, out of date: ${preview.isOutOfSyncWithProject}`);
            }
        } catch (e) {
            note(`could not start: ${message(e)}`);
        } finally {
            try { if (preview) preview.dispose(); } catch (e) { note(`could not close: ${message(e)}`); }
        }
    }
    throw new Error(testWorked
        ? 'Recording works, but not with your preview photo. Try another photo.'
        : 'Lens Studio did not record the preview video.');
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
    const files = { icon: join(output, 'icon.png'), video: join(output, 'preview.mp4'), shot: join(output, 'preview.png'), test: join(output, 'test without photo.mp4') };
    fs.writeFile(files.icon, encodePng(makeIcon(pixels, sticker.box)));
    changeDetails(project, (details) => {
        details.lensName = name;
        details.setIcon(files.icon);
    });
    project.save();

    const log = [];
    const fileName = imported.path.fileName.toString();

    /** Adds the video, saves, and checks the files on disk. */
    const finish = async (problems) => {
        let video = null;
        if (fs.exists(files.video)) {
            video = readMp4(fs.readBytes(files.video));
            const wrong = videoProblems(video);
            problems.push(...wrong);
            if (!wrong.length) changeDetails(project, (details) => details.setVideoPreview(files.video));
        }
        say('Saving and checking...');
        project.save();
        await wait(1500);
        problems.push(...checkSaved(fs, project, { name, before, place, files, fileName }));
        const report = { ok: problems.length === 0, lens: name, problems, placement: place, visible_box: sticker.box, video, log };
        fs.writeFile(join(output, 'report.json'), JSON.stringify(report, null, 2));
        say(`Saved in: ${folder.toString()}`);
        return report;
    };

    const problems = [];
    try {
        await recordPreview(pluginSystem, job.photo, files, say, log);
    } catch (e) {
        problems.push(message(e));
    }
    const report = await finish(problems);

    /** Finishes this lens with a video recorded by hand in the Preview panel. */
    const useVideo = async (/** @type {Editor.Path} */ path) => {
        if (!samePath(model.project.projectFile, project.projectFile)) throw new Error(`Open "${name}" again first.`);
        fs.writeFile(files.video, fs.readBytes(path));
        log.push('video chosen by hand');
        return finish([]);
    };
    return { ...report, useVideo };
}
