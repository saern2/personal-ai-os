// Test images are drawn here; no real stickers are stored in this public repository.
export function cutout(width, height, { solid = false, noise = false } = {}) {
    const rgba = new Uint8Array(width * height * 4);
    for (let y = 0; y < height; y++) {
        for (let x = 0; x < width; x++) {
            const o = (y * width + x) * 4;
            const inside = solid || Math.hypot((x - width / 2) / (width / 2), (y - height * 0.6) / (height * 0.5)) < 1;
            rgba[o] = noise ? (x * 7 + y * 13) & 255 : 200;
            rgba[o + 1] = noise ? (x * y) & 255 : 120;
            rgba[o + 2] = noise ? (x ^ y) & 255 : 90;
            rgba[o + 3] = inside ? 255 : 0;
        }
    }
    return { width, height, rgba };
}

/** Writes a compressed PNG with a chosen row filter, the way image tools do. */
export function realPng({ width, height, rgba }, { level = 6, filter = 4, deflateSync }) {
    const stride = width * 4;
    const raw = Buffer.alloc((stride + 1) * height);
    for (let y = 0; y < height; y++) {
        raw[y * (stride + 1)] = filter;
        for (let x = 0; x < stride; x++) {
            const a = x >= 4 ? rgba[y * stride + x - 4] : 0;
            const b = y ? rgba[(y - 1) * stride + x] : 0;
            const c = x >= 4 && y ? rgba[(y - 1) * stride + x - 4] : 0;
            const pa = Math.abs(b - c), pb = Math.abs(a - c), pc = Math.abs(a + b - 2 * c);
            const paeth = pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
            raw[y * (stride + 1) + 1 + x] = rgba[y * stride + x] - [0, a, b, (a + b) >> 1, paeth][filter];
        }
    }
    const chunk = (type, data) => {
        const head = Buffer.alloc(8);
        head.writeUInt32BE(data.length);
        head.write(type, 4, 'latin1');
        return Buffer.concat([head, data, Buffer.alloc(4)]);
    };
    const ihdr = Buffer.alloc(13);
    ihdr.writeUInt32BE(width, 0);
    ihdr.writeUInt32BE(height, 4);
    ihdr.set([8, 6, 0, 0, 0], 8);
    return new Uint8Array(Buffer.concat([
        Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr), chunk('IDAT', deflateSync(raw, { level })), chunk('IEND', Buffer.alloc(0)),
    ]));
}

/** A minimal MP4 header with the given size and length. */
export function mp4(width, height, seconds, codec = 'avc1') {
    const box = (type, ...parts) => {
        const body = Buffer.concat(parts);
        const head = Buffer.alloc(8);
        head.writeUInt32BE(body.length + 8);
        head.write(type, 4, 'latin1');
        return Buffer.concat([head, body]);
    };
    const mvhd = Buffer.alloc(100);
    mvhd.writeUInt32BE(1000, 12);
    mvhd.writeUInt32BE(seconds * 1000, 16);
    const entry = Buffer.alloc(78);
    entry.writeUInt16BE(width, 24);
    entry.writeUInt16BE(height, 26);
    const stsd = box('stsd', Buffer.from([0, 0, 0, 0, 0, 0, 0, 1]), box(codec, entry));
    return new Uint8Array(box('moov', box('mvhd', mvhd), box('trak', box('mdia', box('minf', box('stbl', stsd))))));
}
