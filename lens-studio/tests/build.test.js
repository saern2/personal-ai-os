import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { deflateSync } from 'node:zlib';
import { fakeFs, openTemplate } from './fake-studio.js';
import { cutout, mp4, realPng } from './images.js';
import { buildLens } from '../plugin/build.js';

function setup(options) {
    const dir = mkdtempSync(join(tmpdir(), 'lens-'));
    writeFileSync(join(dir, 'sticker.png'), realPng(cutout(700, 760), { deflateSync }));
    writeFileSync(join(dir, 'photo.jpg'), 'photo');
    const s = openTemplate(dir, options);
    s.studio.videoBytes = mp4(720, 1280, 5);
    s.studio.hangs = 0;
    s.studio.created = 0;
    const P = (f) => new Editor.Path(join(dir, f));
    const job = { sticker: P('sticker.png'), photo: P('photo.jpg'), folder: new Editor.Path(dir), name: 'Sad Cat' };
    return { ...s, dir, job, run: (j = job) => buildLens({ pluginSystem: {}, model: s.model, fs: fakeFs, say: () => {} }, j) };
}

test('builds a complete lens and leaves the template alone', async () => {
    const t = setup();
    const template = readFileSync(join(t.dir, 'Template.esproj'), 'utf8');
    const r = await t.run();
    assert.deepEqual(r.problems, []);
    assert.equal(readFileSync(join(t.dir, 'Template.esproj'), 'utf8'), template);
    assert.match(readFileSync(join(t.dir, 'Sad Cat/Sad Cat.esproj'), 'utf8'), /lensName: Sad Cat/);
    assert.equal(t.studio.input.sourcePath, t.job.photo);
    assert.deepEqual([t.studio.viewport.x, t.studio.viewport.y, t.studio.ms], [720, 1280, 5000]);
    assert.ok(t.studio.disposed);
    assert.deepEqual(t.model.log, ['removed old.png']);

    const again = await t.run(); // same sticker, name and photo
    assert.deepEqual(again.problems, []);
    assert.match(t.model.project.projectFile.toString(), /Sad Cat 2/);
});

test('opens the copy itself when saving does not switch to it', async () => {
    const t = setup({ saveAsSwitches: false });
    assert.deepEqual((await t.run()).problems, []);
    assert.equal(t.model.log[0], 'opened copy');
});

test('tries the second method when the first gets no answer', async () => {
    const t = setup();
    t.studio.hangs = 1;
    const r = await t.run();
    assert.deepEqual(r.problems, []);
    assert.match(r.log.join(), /method 1: video failed: no answer.*method 2: video recorded/);
});

test('says when the photo is what stops the recording', async () => {
    const t = setup();
    t.studio.hangs = 2;
    const r = await t.run();
    assert.match(r.problems.join(), /not with your preview photo/);
    assert.equal(r.video, null);
});

test('a preview that never answers ends with a report, and a hand-made video finishes the lens', async () => {
    const t = setup();
    t.studio.hangs = 99;
    const r = await t.run();
    assert.equal(r.ok, false);
    assert.match(r.problems.join(), /did not record the preview video/);
    const own = join(t.dir, 'mine.mp4');
    writeFileSync(own, mp4(720, 1280, 5));
    assert.deepEqual((await r.useVideo(new Editor.Path(own))).problems, []);
});

test('a small preview video is reported, not hidden', async () => {
    const t = setup();
    t.studio.videoBytes = mp4(360, 640, 5);
    const r = await t.run();
    assert.equal(r.ok, false);
    assert.match(r.problems.join(), /at least 720 x 1280/);
});

test('settings the editor silently ignores are caught from the saved files', async () => {
    const t = setup();
    const c = t.component;
    Object.defineProperty(c, 'position', { get: () => ({ x: 0.08, y: 0.92 }), set: () => {} });
    const r = await t.run();
    assert.match(r.problems.join(), /position was not saved/);
});

test('missing items and bad names stop before anything is written', async () => {
    const t = setup();
    for (const [change, message] of [
        [{ sticker: null }, /sticker first/], [{ photo: null }, /photo first/], [{ folder: null }, /save first/],
        [{ name: ' ' }, /name first/], [{ name: 'x'.repeat(31) }, /does not allow/],
    ]) await assert.rejects(t.run({ ...t.job, ...change }), message);
    assert.match(t.model.project.projectFile.toString(), /Template/);
});
