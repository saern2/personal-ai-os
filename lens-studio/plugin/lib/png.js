// Small PNG reader/writer. Lens Studio plugins have no image decoder, and the
// sticker's transparent pixels decide where it has to sit on screen.

const SIGNATURE = [137, 80, 78, 71, 13, 10, 26, 10];
export const MAX_TEXTURE_SIZE = 2048; // Snap's limit per side

const LEN_BASE = [3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258];
const LEN_EXTRA = [0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0];
const DIST_BASE = [1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577];
const DIST_EXTRA = [0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13];
const CODE_ORDER = [16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15];

function buildHuffman(lengths) {
    const count = new Uint16Array(16);
    const symbol = new Uint16Array(lengths.length);
    for (const l of lengths) count[l]++;
    count[0] = 0;
    const offsets = new Uint16Array(16);
    for (let i = 1; i < 16; i++) offsets[i] = offsets[i - 1] + count[i - 1];
    for (let i = 0; i < lengths.length; i++) if (lengths[i]) symbol[offsets[lengths[i]]++] = i;
    return { count, symbol };
}

/** Inflates zlib data into a buffer of the exact expected size. */
export function inflate(src, outSize) {
    const out = new Uint8Array(outSize);
    let pos = 2; // zlib header
    let outPos = 0;
    let bitBuf = 0;
    let bitCount = 0;

    const bits = (n) => {
        while (bitCount < n) {
            if (pos >= src.length) throw new Error('The PNG file is cut off.');
            bitBuf |= src[pos++] << bitCount;
            bitCount += 8;
        }
        const v = bitBuf & ((1 << n) - 1);
        bitBuf >>>= n;
        bitCount -= n;
        return v;
    };
    const decode = (h) => {
        let code = 0, first = 0, index = 0;
        for (let len = 1; len < 16; len++) {
            code |= bits(1);
            const c = h.count[len];
            if (code - c < first) return h.symbol[index + (code - first)];
            index += c;
            first = (first + c) << 1;
            code <<= 1;
        }
        throw new Error('The PNG file is damaged.');
    };

    let last = 0;
    while (!last) {
        last = bits(1);
        const type = bits(2);
        if (type === 0) {
            bitBuf = 0;
            bitCount = 0;
            const len = src[pos] | (src[pos + 1] << 8);
            pos += 4;
            if (pos + len > src.length || outPos + len > outSize) throw new Error('The PNG file is damaged.');
            out.set(src.subarray(pos, pos + len), outPos);
            pos += len;
            outPos += len;
            continue;
        }
        if (type === 3) throw new Error('The PNG file is damaged.');
        let lit, dist;
        if (type === 1) {
            const l = new Uint8Array(288);
            l.fill(8, 0, 144); l.fill(9, 144, 256); l.fill(7, 256, 280); l.fill(8, 280, 288);
            lit = buildHuffman(l);
            dist = buildHuffman(new Uint8Array(30).fill(5));
        } else {
            const nLit = bits(5) + 257, nDist = bits(5) + 1, nCode = bits(4) + 4;
            const cl = new Uint8Array(19);
            for (let i = 0; i < nCode; i++) cl[CODE_ORDER[i]] = bits(3);
            const clTree = buildHuffman(cl);
            const lengths = new Uint8Array(nLit + nDist);
            let i = 0;
            while (i < lengths.length) {
                const sym = decode(clTree);
                if (sym < 16) { lengths[i++] = sym; continue; }
                let value = 0, repeat;
                if (sym === 16) { value = lengths[i - 1]; repeat = 3 + bits(2); }
                else if (sym === 17) repeat = 3 + bits(3);
                else repeat = 11 + bits(7);
                while (repeat-- && i < lengths.length) lengths[i++] = value;
            }
            lit = buildHuffman(lengths.subarray(0, nLit));
            dist = buildHuffman(lengths.subarray(nLit));
        }
        for (;;) {
            const sym = decode(lit);
            if (sym === 256) break;
            if (sym < 256) {
                if (outPos >= outSize) throw new Error('The PNG file is damaged.');
                out[outPos++] = sym;
                continue;
            }
            const li = sym - 257;
            const len = LEN_BASE[li] + bits(LEN_EXTRA[li]);
            const ds = decode(dist);
            const d = DIST_BASE[ds] + bits(DIST_EXTRA[ds]);
            if (d > outPos || outPos + len > outSize) throw new Error('The PNG file is damaged.');
            for (let k = 0; k < len; k++, outPos++) out[outPos] = out[outPos - d];
        }
    }
    if (outPos !== outSize) throw new Error('The PNG file is damaged.');
    return out;
}

const u32 = (b, o) => ((b[o] << 24) | (b[o + 1] << 16) | (b[o + 2] << 8) | b[o + 3]) >>> 0;

/** Decodes an 8-bit PNG to RGBA. Throws a plain-English error when it can't be used. */
export function decodePng(bytes) {
    if (bytes.length < 33 || SIGNATURE.some((v, i) => bytes[i] !== v)) {
        throw new Error('The sticker is not a PNG. Choose the version with the background removed.');
    }
    let width = 0, height = 0, colorType = 0, palette = null, paletteAlpha = null;
    const idat = [];
    let idatSize = 0;
    for (let o = 8; o + 12 <= bytes.length;) {
        const len = u32(bytes, o);
        const type = String.fromCharCode(bytes[o + 4], bytes[o + 5], bytes[o + 6], bytes[o + 7]);
        const data = bytes.subarray(o + 8, o + 8 + len);
        if (type === 'IHDR') {
            width = u32(data, 0);
            height = u32(data, 4);
            colorType = data[9];
            if (data[8] !== 8 || data[12] !== 0) {
                throw new Error('This PNG type is not supported. Save it again as a normal 8-bit PNG.');
            }
            if (width > MAX_TEXTURE_SIZE || height > MAX_TEXTURE_SIZE) {
                throw new Error(`The sticker is ${width} x ${height}. Snapchat allows up to ${MAX_TEXTURE_SIZE} x ${MAX_TEXTURE_SIZE}.`);
            }
        } else if (type === 'PLTE') palette = data;
        else if (type === 'tRNS') paletteAlpha = data;
        else if (type === 'IDAT') { idat.push(data); idatSize += data.length; }
        else if (type === 'IEND') break;
        o += 12 + len;
    }
    const channels = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[colorType];
    if (!width || !height || !channels) throw new Error('The PNG file is damaged.');

    const packed = new Uint8Array(idatSize);
    let p = 0;
    for (const part of idat) { packed.set(part, p); p += part.length; }

    const stride = width * channels;
    const raw = inflate(packed, (stride + 1) * height);
    const px = new Uint8Array(stride * height);
    for (let y = 0; y < height; y++) {
        const filter = raw[y * (stride + 1)];
        const src = y * (stride + 1) + 1;
        const dst = y * stride;
        for (let x = 0; x < stride; x++) {
            const a = x >= channels ? px[dst + x - channels] : 0;
            const b = y ? px[dst + x - stride] : 0;
            const c = x >= channels && y ? px[dst + x - stride - channels] : 0;
            let pred = 0;
            if (filter === 1) pred = a;
            else if (filter === 2) pred = b;
            else if (filter === 3) pred = (a + b) >> 1;
            else if (filter === 4) {
                const pa = Math.abs(b - c), pb = Math.abs(a - c), pc = Math.abs(a + b - 2 * c);
                pred = pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
            }
            px[dst + x] = raw[src + x] + pred;
        }
    }

    const rgba = new Uint8Array(width * height * 4);
    for (let i = 0, o = 0; i < width * height; i++, o += 4) {
        const s = i * channels;
        if (colorType === 6) {
            rgba[o] = px[s]; rgba[o + 1] = px[s + 1]; rgba[o + 2] = px[s + 2]; rgba[o + 3] = px[s + 3];
        } else if (colorType === 2) {
            rgba[o] = px[s]; rgba[o + 1] = px[s + 1]; rgba[o + 2] = px[s + 2]; rgba[o + 3] = 255;
        } else if (colorType === 3) {
            const k = px[s];
            rgba[o] = palette[k * 3]; rgba[o + 1] = palette[k * 3 + 1]; rgba[o + 2] = palette[k * 3 + 2];
            rgba[o + 3] = paletteAlpha && k < paletteAlpha.length ? paletteAlpha[k] : 255;
        } else {
            rgba[o] = rgba[o + 1] = rgba[o + 2] = px[s];
            rgba[o + 3] = colorType === 4 ? px[s + 1] : 255;
        }
    }
    return { width, height, rgba };
}

let crcTable = null;
function crc32(bytes) {
    if (!crcTable) {
        crcTable = new Uint32Array(256);
        for (let n = 0; n < 256; n++) {
            let c = n;
            for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
            crcTable[n] = c >>> 0;
        }
    }
    let c = 0xffffffff;
    for (let i = 0; i < bytes.length; i++) c = crcTable[(c ^ bytes[i]) & 255] ^ (c >>> 8);
    return (c ^ 0xffffffff) >>> 0;
}

/** Writes RGBA pixels as an uncompressed PNG. Only used for the small lens icon. */
export function encodePng({ width, height, rgba }) {
    const stride = width * 4;
    const raw = new Uint8Array((stride + 1) * height);
    for (let y = 0; y < height; y++) raw.set(rgba.subarray(y * stride, (y + 1) * stride), y * (stride + 1) + 1);

    const blocks = Math.ceil(raw.length / 65535);
    const z = new Uint8Array(2 + blocks * 5 + raw.length + 4);
    z[0] = 0x78; z[1] = 0x01;
    let o = 2, a = 1, b = 0;
    for (let i = 0; i < raw.length; i += 65535) {
        const part = raw.subarray(i, i + 65535);
        z[o++] = i + 65535 >= raw.length ? 1 : 0;
        z[o++] = part.length & 255; z[o++] = part.length >> 8;
        z[o++] = ~part.length & 255; z[o++] = (~part.length >> 8) & 255;
        z.set(part, o);
        o += part.length;
    }
    for (let i = 0; i < raw.length; i++) { a = (a + raw[i]) % 65521; b = (b + a) % 65521; }
    z[o++] = b >> 8; z[o++] = b & 255; z[o++] = a >> 8; z[o++] = a & 255;

    const be = (v) => [(v >>> 24) & 255, (v >>> 16) & 255, (v >>> 8) & 255, v & 255];
    const chunk = (type, data) => {
        const body = new Uint8Array(4 + data.length);
        for (let i = 0; i < 4; i++) body[i] = type.charCodeAt(i);
        body.set(data, 4);
        const full = new Uint8Array(12 + data.length);
        full.set(be(data.length), 0);
        full.set(body, 4);
        full.set(be(crc32(body)), 8 + data.length);
        return full;
    };
    const parts = [
        Uint8Array.from(SIGNATURE),
        chunk('IHDR', Uint8Array.from([...be(width), ...be(height), 8, 6, 0, 0, 0])),
        chunk('IDAT', z),
        chunk('IEND', new Uint8Array(0)),
    ];
    const out = new Uint8Array(parts.reduce((n, x) => n + x.length, 0));
    let at = 0;
    for (const x of parts) { out.set(x, at); at += x.length; }
    return out;
}
