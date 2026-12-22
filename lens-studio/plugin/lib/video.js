// Reads size, length and codec from an MP4 to check it against the preview
// rules shown in Lens Studio: 9:16, at least 720 x 1280, 3-10 seconds, up to 32 MB, H.264.

const u32 = (b, o) => ((b[o] << 24) | (b[o + 1] << 16) | (b[o + 2] << 8) | b[o + 3]) >>> 0;
const CONTAINERS = ['moov', 'trak', 'mdia', 'minf', 'stbl'];

export function readMp4(bytes) {
    const info = { width: 0, height: 0, seconds: 0, codec: '', bytes: bytes.length };
    const walk = (start, end) => {
        for (let o = start; o + 8 <= end;) {
            let size = u32(bytes, o), head = 8;
            const type = String.fromCharCode(bytes[o + 4], bytes[o + 5], bytes[o + 6], bytes[o + 7]);
            if (size === 1) { size = u32(bytes, o + 8) * 4294967296 + u32(bytes, o + 12); head = 16; }
            else if (size === 0) size = end - o;
            if (size < head) return;
            const d = o + head, stop = Math.min(end, o + size);
            if (CONTAINERS.includes(type)) walk(d, stop);
            else if (type === 'mvhd') {
                const v1 = bytes[d] === 1;
                const scale = u32(bytes, d + (v1 ? 20 : 12));
                const length = v1 ? u32(bytes, d + 24) * 4294967296 + u32(bytes, d + 28) : u32(bytes, d + 16);
                info.seconds = scale ? length / scale : 0;
            } else if (type === 'stsd') {
                const e = d + 8; // first sample entry
                const codec = String.fromCharCode(bytes[e + 4], bytes[e + 5], bytes[e + 6], bytes[e + 7]);
                if (['avc1', 'avc3', 'hvc1', 'hev1', 'mp4v', 'vp09', 'av01'].includes(codec)) {
                    info.codec = codec;
                    info.width = (bytes[e + 32] << 8) | bytes[e + 33];
                    info.height = (bytes[e + 34] << 8) | bytes[e + 35];
                }
            }
            o += size;
        }
    };
    walk(0, bytes.length);
    return info;
}

export function videoProblems(v) {
    const problems = [];
    if (!v.width || !v.height) return ['The preview video could not be read.'];
    if (Math.abs(v.width / v.height - 9 / 16) > 0.01) problems.push(`The preview video is ${v.width} x ${v.height}, not 9:16.`);
    if (v.width < 720 || v.height < 1280) problems.push(`The preview video is ${v.width} x ${v.height}. It must be at least 720 x 1280.`);
    if (v.seconds < 3 || v.seconds > 10) problems.push(`The preview video is ${v.seconds.toFixed(1)} seconds. It must be 3 to 10.`);
    if (v.bytes > 32 * 1024 * 1024) problems.push('The preview video is larger than 32 MB.');
    if (!v.codec.startsWith('avc')) problems.push('The preview video is not H.264.');
    return problems;
}
