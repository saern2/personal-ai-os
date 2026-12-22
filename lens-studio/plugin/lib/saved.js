// Reads the saved project files back from disk. This is the real proof that a
// setting was applied, whatever the editor reported.

/** Values of the Screen Sticker component inside a Scene.scene file. */
export function readSceneSticker(text) {
    const block = text.split(/^- !</m).find((b) => b.startsWith('ScriptComponent/') && /^\s+Name: Screen Sticker\s*$/m.test(b));
    if (!block) return null;
    // An earlier "ScriptInputsDefault" section repeats the same names with other meanings.
    const inputs = block.slice(block.search(/^\s+ScriptInputs:/m));
    const vec = (name) => {
        const m = inputs.match(new RegExp(`^\\s+${name}: !<Vec2> \\{x: ([-\\d.e]+), y: ([-\\d.e]+)\\}`, 'm'));
        return m ? { x: Number(m[1]), y: Number(m[2]) } : null;
    };
    const texture = inputs.match(/^\s+texture: !<reference\.Texture> ([0-9a-f-]{36})/m);
    const safe = inputs.match(/^\s+forceSafeArea: (true|false)\s*$/m);
    return {
        texture: texture ? texture[1] : null,
        position: vec('position'),
        scale: vec('scale'),
        forceSafeArea: safe ? safe[1] === 'true' : null,
    };
}

/** Texture id written in an imported image's .meta file. */
export function readMetaTexture(text) {
    const m = text.match(/^\s+PrimaryAsset: !<reference[^>]*> ([0-9a-f-]{36})/m);
    return m ? m[1] : null;
}

/** Lens name and media fingerprints written in the .esproj file. */
export function readProjectInfo(text) {
    const get = (key) => {
        const m = text.match(new RegExp(`^  ${key}: (.*?)\\s*$`, 'm'));
        if (!m) return '';
        const v = m[1];
        if (v.startsWith('"')) { try { return JSON.parse(v); } catch (e) { return v; } }
        if (v.startsWith("'")) return v.slice(1, -1).replace(/''/g, "'");
        return v;
    };
    return { lensName: get('lensName'), iconHash: get('iconHash'), videoHash: get('videoPreviewHash') };
}
