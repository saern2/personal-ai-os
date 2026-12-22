// Sticker checks, placement and icon. Everything here is plain math on pixels,
// so it is tested outside Lens Studio.

/** The lens camera picture is 9:16. */
export const SCREEN_ASPECT = 9 / 16;

/** The look from the hand-made lenses: bottom right, about 60% of the width. */
export const STYLE = {
    width: 0.6,          // visible sticker width, as a share of the screen width
    maxHeight: 0.42,     // visible sticker height, as a share of the screen height
    overRight: 0.01,     // how far the sticker runs past the right edge (hides cut lines)
    overBottom: 0.02,    // how far it runs past the bottom edge
};

const VISIBLE_ALPHA = 20;

/** Finds the visible part of the sticker and rejects images with a leftover background. */
export function analyseSticker({ width, height, rgba }) {
    let left = width, top = height, right = -1, bottom = -1, clear = 0;
    for (let y = 0; y < height; y++) {
        for (let x = 0; x < width; x++) {
            if (rgba[(y * width + x) * 4 + 3] > VISIBLE_ALPHA) {
                if (x < left) left = x;
                if (x > right) right = x;
                if (y < top) top = y;
                if (y > bottom) bottom = y;
            } else clear++;
        }
    }
    if (right < 0) throw new Error('The sticker is completely transparent.');
    const clearShare = clear / (width * height);

    // A cut-out always leaves see-through corners at the top.
    const corner = (cx) => {
        const n = Math.max(2, Math.round(Math.min(width, height) * 0.03));
        let solid = 0;
        for (let y = 0; y < n; y++) {
            for (let x = 0; x < n; x++) {
                const px = cx ? width - 1 - x : x;
                if (rgba[(y * width + px) * 4 + 3] > VISIBLE_ALPHA) solid++;
            }
        }
        return solid / (n * n) > 0.5;
    };
    if (clearShare < 0.03 || (corner(0) && corner(1))) {
        throw new Error('The sticker still has its background. Remove the background first.');
    }
    const box = { left, top, right: right + 1, bottom: bottom + 1 };
    if (Math.max(box.right - box.left, box.bottom - box.top) < 300) {
        throw new Error('The sticker is too small and would look blurry. Use one at least 300 pixels wide or tall.');
    }
    return { width, height, box, clearShare };
}

/**
 * On-screen rectangle the "Screen Sticker" component draws, in screen shares
 * from the top left. Mirrors setTransformAnchors() in Snap's component.
 */
export function stickerRect(width, height, position, scale, aspect = SCREEN_ASPECT) {
    const total = width / height / aspect;
    const w = total > 1 ? scale.x : total * scale.x;
    const h = total > 1 ? scale.y / total : scale.y;
    return { left: position.x - w / 2, right: position.x + w / 2, top: position.y - h / 2, bottom: position.y + h / 2 };
}

/** Same rectangle for the visible pixels only. */
export function visibleRect(sticker, position, scale) {
    const r = stickerRect(sticker.width, sticker.height, position, scale);
    const { box, width, height } = sticker;
    const w = r.right - r.left, h = r.bottom - r.top;
    return {
        left: r.left + (box.left / width) * w,
        right: r.left + (box.right / width) * w,
        top: r.top + (box.top / height) * h,
        bottom: r.top + (box.bottom / height) * h,
    };
}

const round = (v) => Math.round(v * 10000) / 10000;

/** Works out position and scale so the visible sticker sits in the bottom right corner. */
export function placeSticker(sticker, style = STYLE) {
    const { width, height, box } = sticker;
    const visibleW = box.right - box.left, visibleH = box.bottom - box.top;
    // Share of the screen width covered by one sticker pixel.
    let unit = style.width / visibleW;
    const tall = (visibleH * unit * SCREEN_ASPECT) / style.maxHeight;
    if (tall > 1) unit /= tall;

    const w = width * unit, h = height * unit * SCREEN_ASPECT;
    const total = width / height / SCREEN_ASPECT;
    const s = round(total > 1 ? w : h);
    const left = 1 + style.overRight - box.right * unit;
    const top = 1 + style.overBottom - box.bottom * unit * SCREEN_ASPECT;
    return {
        position: { x: round(left + w / 2), y: round(top + h / 2) },
        scale: { x: s, y: s }, // always equal, so the sticker is never stretched
    };
}

/** Lists what is wrong with a placement. An empty list means it is fine. */
export function placementProblems(sticker, position, scale, style = STYLE) {
    const v = visibleRect(sticker, position, scale);
    const problems = [];
    if (Math.abs(scale.x - scale.y) > 0.001) problems.push('The sticker is stretched.');
    if (v.right < 0.99 || v.right > 1.05) problems.push('The sticker is not against the right edge.');
    if (v.bottom < 1 || v.bottom > 1.06) problems.push('The sticker is not sitting on the bottom edge.');
    if (v.top < 1 - style.maxHeight) problems.push('The sticker is so tall that it could cover the face.');
    if (v.left < 0.3) problems.push('The sticker is too wide.');
    return problems;
}

/** Builds the round 320 x 320 icon in the same style Lens Studio makes. */
export function makeIcon({ width, height, rgba }, box) {
    const size = 320, mid = size / 2, outer = 158, white = 153, inner = 134;
    const out = new Uint8Array(size * size * 4);
    const bw = box.right - box.left, bh = box.bottom - box.top;
    const k = (inner * 2) / Math.max(bw, bh);
    const x0 = mid - (bw * k) / 2;
    const y0 = box.bottom >= height - 2 ? mid + inner - bh * k : mid - (bh * k) / 2;

    // Average of the sticker pixels under one icon pixel, with colour weighted by opacity.
    const sample = (x, y) => {
        const sx0 = box.left + (x - x0) / k, sy0 = box.top + (y - y0) / k;
        const step = Math.max(1, Math.ceil(1 / k));
        let r = 0, g = 0, b = 0, a = 0;
        for (let j = 0; j < step; j++) {
            for (let i = 0; i < step; i++) {
                const sx = Math.floor(sx0 + (i + 0.5) / (step * k)), sy = Math.floor(sy0 + (j + 0.5) / (step * k));
                if (sx < box.left || sy < box.top || sx >= box.right || sy >= box.bottom) continue;
                const o = (sy * width + sx) * 4, al = rgba[o + 3];
                r += rgba[o] * al; g += rgba[o + 1] * al; b += rgba[o + 2] * al; a += al;
            }
        }
        return a ? [r / a, g / a, b / a, a / (step * step * 255)] : [0, 0, 0, 0];
    };
    const cover = (d, radius) => Math.min(1, Math.max(0, radius - d + 0.5));

    for (let y = 0; y < size; y++) {
        for (let x = 0; x < size; x++) {
            const d = Math.hypot(x + 0.5 - mid, y + 0.5 - mid);
            const alpha = cover(d, outer);
            if (!alpha) continue;
            let c = [0, 0, 0];
            const w = cover(d, white);
            c = c.map((v) => v + (255 - v) * w);
            const n = cover(d, inner);
            if (n) {
                const s = sample(x, y), back = [215, 219, 221];
                c = c.map((v, i) => v + (back[i] + (s[i] - back[i]) * s[3] - v) * n);
            }
            const o = (y * size + x) * 4;
            out[o] = Math.round(c[0]); out[o + 1] = Math.round(c[1]); out[o + 2] = Math.round(c[2]);
            out[o + 3] = Math.round(alpha * 255);
        }
    }
    return { width: size, height: size, rgba: out };
}
