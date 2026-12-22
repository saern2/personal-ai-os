import test from 'node:test';
import assert from 'node:assert/strict';
import { deflateSync } from 'node:zlib';
import { decodePng, encodePng } from '../plugin/lib/png.js';
import { analyseSticker, makeIcon, placementProblems, placeSticker, stickerRect, visibleRect } from '../plugin/lib/sticker.js';
import { videoProblems } from '../plugin/lib/video.js';
import { readProjectInfo } from '../plugin/lib/saved.js';
import { cutout, realPng } from './images.js';

const close = (a, b, eps = 0.006) => assert.ok(Math.abs(a - b) < eps, `${a} is not close to ${b}`);

test('PNG decoding matches the source pixels for every filter and compression type', () => {
    for (const level of [0, 1, 9]) {
        for (const filter of [0, 1, 2, 3, 4]) {
            const img = cutout(64, 80, { noise: true });
            assert.deepEqual(decodePng(realPng(img, { level, filter, deflateSync })).rgba, img.rgba);
        }
    }
});

test('the icon writer produces a file our reader and zlib rules accept', () => {
    const img = cutout(400, 420);
    const icon = makeIcon(img, analyseSticker(img).box);
    assert.deepEqual([icon.width, icon.height], [320, 320]);
    assert.equal(icon.rgba[3], 0, 'corner is transparent');
    assert.deepEqual(decodePng(encodePng(icon)).rgba, icon.rgba);
});

test('the placement formula reproduces the hand-made "Wait A Minute" lens', () => {
    // 735 x 787 image at 0.71/0.84 and 0.60/0.70. Edges measured in its own preview video.
    const r = visibleRect({ width: 735, height: 787, box: { left: 4, top: 100, right: 735, bottom: 787 } }, { x: 0.71, y: 0.84 }, { x: 0.6, y: 0.7 });
    close(r.left, 298 / 720);
    close(r.top, 875 / 1280);
});

test('a square cat at 0.73/0.85/0.60 touches the bottom right corner', () => {
    const r = stickerRect(800, 800, { x: 0.73, y: 0.85 }, { x: 0.6, y: 0.6 });
    close(r.right, 1.03);
    close(r.bottom, 1.019);
});

test('every sticker shape lands in the corner, unstretched and below the face', () => {
    for (const [w, h, box] of [
        [800, 800, { left: 0, top: 0, right: 800, bottom: 800 }],
        [1200, 500, { left: 0, top: 0, right: 1200, bottom: 500 }],
        [500, 1500, { left: 0, top: 0, right: 500, bottom: 1500 }],
        [735, 787, { left: 4, top: 100, right: 735, bottom: 787 }],
        [1000, 1000, { left: 300, top: 300, right: 700, bottom: 600 }],
        [450, 800, { left: 20, top: 100, right: 430, bottom: 790 }],
    ]) {
        const s = { width: w, height: h, box };
        const p = placeSticker(s);
        assert.deepEqual(placementProblems(s, p.position, p.scale), [], `${w}x${h}`);
        const v = visibleRect(s, p.position, p.scale);
        close(v.right, 1.01);
        close(v.bottom, 1.02);
        assert.ok(v.right - v.left <= 0.601);
    }
});

test('bad placements are reported', () => {
    const s = { width: 800, height: 800, box: { left: 0, top: 0, right: 800, bottom: 800 } };
    assert.match(placementProblems(s, { x: 0.71, y: 0.84 }, { x: 0.6, y: 0.7 }).join(), /stretched/);
    assert.match(placementProblems(s, { x: 0.08, y: 0.92 }, { x: 0.3, y: 0.3 }).join(), /right edge/);
});

test('stickers that are not clean cut-outs are refused', () => {
    assert.throws(() => decodePng(Uint8Array.from([255, 216, 255, ...new Array(60).fill(0)])), /not a PNG/);
    assert.throws(() => analyseSticker(cutout(400, 400, { solid: true })), /still has its background/);
    assert.throws(() => analyseSticker(cutout(100, 100)), /too small/);
    assert.throws(() => analyseSticker({ width: 400, height: 400, rgba: new Uint8Array(640000) }), /completely transparent/);
});

test('preview video rules', () => {
    const good = { width: 720, height: 1280, seconds: 5, codec: 'avc1', bytes: 1e6 };
    assert.deepEqual(videoProblems(good), []);
    assert.equal(videoProblems({ ...good, width: 360, height: 640 }).length, 1);
    assert.equal(videoProblems({ ...good, seconds: 2 }).length, 1);
    assert.equal(videoProblems({ ...good, codec: 'hvc1' }).length, 1);
});

test('quoted lens names are read correctly', () => {
    assert.equal(readProjectInfo('metaInfo:\n  lensName: "Wait: \\"A\\" Minute"\n').lensName, 'Wait: "A" Minute');
    assert.equal(readProjectInfo("metaInfo:\n  lensName: 'It''s me'\n").lensName, "It's me");
});
