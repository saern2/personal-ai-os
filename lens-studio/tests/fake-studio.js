// A stand-in for Lens Studio that keeps the project as real files on disk,
// so the whole build runs the way it will inside the editor.
import { registerHooks } from 'node:module';
import * as nfs from 'node:fs';
import * as path from 'node:path';
import { createHash } from 'node:crypto';

class FakePath {
    constructor(s) { this.s = s; }
    toString() { return this.s; }
    appended(p) { return new FakePath(path.join(this.s, p.s)); }
    get isEmpty() { return !this.s; }
    get fileName() { return new FakePath(path.basename(this.s)); }
}
globalThis.vec2 = class { constructor(x, y) { this.x = x; this.y = y; } };
globalThis.Editor = {
    Path: FakePath,
    Size: class { constructor(x, y) { this.x = x; this.y = y; } },
    isNull: (v) => v === null || v === undefined,
    Model: { MetaInfo: { isLensNameValid: (n) => n.length <= 30 } },
};

export const fakeFs = {
    exists: (p) => nfs.existsSync(p.s),
    createDir: (p, o) => nfs.mkdirSync(p.s, o),
    readFile: (p) => nfs.readFileSync(p.s, 'utf8'),
    readBytes: (p) => new Uint8Array(nfs.readFileSync(p.s)),
    writeFile: (p, d) => nfs.writeFileSync(p.s, d),
    readDir: (p, o) => nfs.readdirSync(p.s, o).map((f) => new FakePath(f)),
};

// The build waits for a slow editor. Run its timers 200 times faster here.
const realTimeout = globalThis.setTimeout;
globalThis.setTimeout = (f, ms) => realTimeout(f, ms / 200);

const studio = { videoBytes: null, hangs: 0, created: 0 };
globalThis.__fakeStudio = studio;
const LENS_PREVIEW = `
const s = globalThis.__fakeStudio;
export class LensPreviewOptions {}
export class LensPreview {
  config = { upscale: 0 }; pauseReason = undefined;
  constructor() { this.n = ++s.created; }
  setViewport(v) { s.viewport = v; } refresh() {} resume() {} dispose() { s.disposed = true; }
  stuck() { return this.n <= s.hangs; }
  tryScreenshot() { return this.stuck() ? new Promise(() => {}) : Promise.resolve({ width: 720, height: 1280, save: (p) => s.write(p, new Uint8Array([1])) }); }
  recordVideo(ms) {
    if (this.stuck()) return new Promise(() => {});
    s.input = this.config.input; s.upscale = this.config.upscale; s.ms = ms;
    return Promise.resolve({ save: (p) => s.write(p, s.videoBytes) });
  }
}`;
const PREVIEW = `export class Config {} export class Input {} export const StreamType = { Multimedia: 'Multimedia' }; export const CameraView = { Front: 0 };`;
studio.write = (p, d) => nfs.writeFileSync(p.s, d);
const modules = { 'LensStudio:LensPreview': LENS_PREVIEW, 'LensStudio:Preview': PREVIEW };
registerHooks({
    resolve: (spec, ctx, next) => (modules[spec] ? { url: `fake:${spec}`, shortCircuit: true } : next(spec, ctx)),
    load: (url, ctx, next) => (url.startsWith('fake:')
        ? { format: 'module', source: modules[url.slice(5)], shortCircuit: true } : next(url, ctx)),
});

const SCENE = (c) => `- !<Scene/0>
- !<ScriptComponent/a9a94d2c-849c-4990-8f2d-4d88fa2adf77>
  Name: Screen Sticker
  Enabled: true
  ScriptInputsDefault:
    rotation: true
    forceSafeArea: true
  ScriptInputs:
    "":
      texture: !<reference.Texture> ${c.texture.id}
      position: !<Vec2> {x: ${c.position.x.toFixed(6)}, y: ${c.position.y.toFixed(6)}}
      scale: !<Vec2> {x: ${c.scale.x.toFixed(6)}, y: ${c.scale.y.toFixed(6)}}
      forceSafeArea: ${c.forceSafeArea}
- !<ScriptComponent/b4f54809-e09d-4146-975c-85afdf59e069>
  Name: TweenBlock
`;

export function openTemplate(dir, { ignoreInputs = false, saveAsSwitches = true } = {}) {
    const old = { id: '11111111-1111-1111-1111-111111111111', fileMeta: { assetTreePath: 'old.png', isPackedPackageItem: false } };
    const component = {
        inputNames: ['texture', 'position', 'scale', 'rotation', 'forceSafeArea'],
        texture: old, position: { x: 0.73, y: 0.85 }, scale: { x: 0.6, y: 0.6 }, rotation: 0, forceSafeArea: true,
    };
    const model = { log: [] };
    const md5 = (f) => (nfs.existsSync(f) ? createHash('md5').update(nfs.readFileSync(f)).digest('hex') : '');
    let details;
    const project = {
        projectFile: new FakePath(path.join(dir, 'Template.esproj')),
        get projectDirectory() { return new FakePath(path.dirname(this.projectFile.s)); },
        get assetsDirectory() { return this.projectDirectory.appended(new FakePath('Assets')); },
        scene: { findComponents: () => [ignoreInputs ? Object.freeze({ ...component }) : component, { inputNames: ['tweenPrefab'] }] },
        // Like the real editor, this hands out a copy that has to be stored back.
        get metaInfo() { return { ...details }; },
        set metaInfo(m) { details = { ...m }; },
        startDetails: {
            lensName: 'Beluga cat meme', icon: '', video: '',
            setIcon(p) { const f = path.join(project.projectDirectory.s, 'icon.png'); nfs.copyFileSync(p.s, f); this.icon = md5(f); },
            setVideoPreview(p) { const f = path.join(project.projectDirectory.s, 'preview.mp4'); nfs.copyFileSync(p.s, f); this.video = md5(f); },
        },
        assetManager: {
            remove: (p) => model.log.push(`removed ${p}`),
            async importExternalFileAsync(p) {
                const file = path.basename(p.s), id = '22222222-2222-2222-2222-222222222222';
                nfs.copyFileSync(p.s, path.join(project.assetsDirectory.s, file));
                nfs.writeFileSync(path.join(project.assetsDirectory.s, `${file}.meta`), `- !<AssetImportMetadata/x>\n  PrimaryAsset: !<reference> ${id}\n`);
                return { primary: { id }, path: new FakePath(file) };
            },
        },
        save() {
            const d = this.projectDirectory.s;
            nfs.mkdirSync(path.join(d, 'Assets'), { recursive: true });
            nfs.writeFileSync(path.join(d, 'Assets/Scene.scene'), SCENE(this.scene.findComponents()[0]));
            nfs.writeFileSync(this.projectFile.s, `metaInfo:\n  lensName: ${details.lensName}\n  iconHash: ${details.icon || '""'}\n  videoPreviewHash: ${details.video || '""'}\n`);
        },
        saveTo(p) {
            const from = this.projectFile;
            this.projectFile = p;
            this.save();
            if (!saveAsSwitches) this.projectFile = from;
        },
    };
    details = { ...project.startDetails };
    model.project = project;
    model.openProject = (p) => { model.log.push('opened copy'); project.projectFile = p; };
    project.save();
    return { model, component, studio };
}
