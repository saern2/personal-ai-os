import * as Ui from 'LensStudio:Ui';
import * as fs from 'LensStudio:FileSystem';
import { PanelPlugin, Descriptor } from 'LensStudio:PanelPlugin';
import { buildLens } from './build.js';

export class LensBuilderPanel extends PanelPlugin {
    static descriptor() {
        const d = new Descriptor();
        d.id = 'com.personalaios.lensbuilder3';
        d.name = 'Lens Builder 3';
        d.description = 'Builds a finished sticker lens from one transparent image.';
        d.dependencies = [Editor.Model.IModel, Ui.IGui];
        d.isUnique = true;
        d.defaultDockState = Ui.DockState.Detached;
        d.defaultSize = new Ui.Size(440, 520);
        d.minimumSize = new Ui.Size(320, 400);
        d.menuActionHierarchy = ['Window', 'Lens Builder 3'];
        return d;
    }

    constructor(pluginSystem, descriptor) {
        super(pluginSystem, descriptor);
        this.connections = [];
        this.job = { sticker: null, photo: null, folder: null };
        this.busy = false;
        this.useVideo = null;
        this.lines = [];
    }

    createWidget(parent) {
        const gui = /** @type {Ui.IGui} */ (this.pluginSystem.findInterface(Ui.IGui));
        const root = new Ui.Widget(parent);
        const layout = new Ui.BoxLayout();
        layout.setDirection(Ui.Direction.TopToBottom);
        layout.setContentsMargins(12, 12, 12, 12);
        layout.spacing = 8;
        root.layout = layout;

        const label = (text) => {
            const l = new Ui.Label(root);
            l.text = text;
            l.wordWrap = true;
            layout.addWidget(l);
            return l;
        };
        const picker = (caption, key, choose) => {
            const button = new Ui.PushButton(root);
            button.text = caption;
            layout.addWidget(button);
            const chosen = label('Nothing chosen yet');
            this.connections.push(button.onClick.connect(() => {
                if (this.busy) return;
                const path = choose();
                if (!path || path.isEmpty) return;
                this.job[key] = path;
                chosen.text = path.toString();
            }));
        };
        const file = (caption, filter) => () =>
            gui.dialogs.selectFileToOpen({ caption, filter, options: Ui.Dialogs.Options.Usual }, new Editor.Path(''));

        label('Version 3. Open your template lens first, then fill in the four items below.');
        picker('1. Choose sticker (transparent PNG)', 'sticker', file('Choose the sticker', '*.png'));
        picker('2. Choose preview photo', 'photo', file('Choose the preview photo', '*.png *.jpg *.jpeg'));
        picker('3. Choose where to save', 'folder', () =>
            gui.dialogs.selectFolderToOpen({ caption: 'Choose where to save', filter: '', options: Ui.Dialogs.Options.DirectoriesOnly }, new Editor.Path('')));
        const name = new Ui.LineEdit(root);
        name.placeholderText = '4. Lens name';
        layout.addWidget(name);

        const build = new Ui.PushButton(root);
        build.text = 'Build lens';
        layout.addWidget(build);
        const manual = new Ui.PushButton(root);
        manual.text = 'Use a video I recorded';
        manual.visible = false;
        layout.addWidget(manual);
        const status = label('Ready.');
        layout.addStretch(1);

        const say = (text) => {
            this.lines.push(text);
            status.text = this.lines.join('\n');
            console.log(`[Lens Builder] ${text}`);
        };
        const run = async (work) => {
            if (this.busy) return;
            this.lines = [];
            this.busy = true;
            build.enabled = false;
            manual.enabled = false;
            try {
                const result = await work();
                this.useVideo = result.useVideo || this.useVideo;
                manual.visible = !result.ok;
                say(result.ok ? 'DONE. All checks passed.' : `NOT READY:\n- ${result.problems.join('\n- ')}`);
                if (!result.ok && result.log.length) say(`Details:\n${result.log.join('\n')}`);
            } catch (e) {
                say(`STOPPED: ${e && e.message ? e.message : e}`);
            } finally {
                this.busy = false;
                build.enabled = true;
                manual.enabled = true;
            }
        };
        this.connections.push(build.onClick.connect(() => run(() => {
            const model = /** @type {Editor.Model.IModel} */ (this.pluginSystem.findInterface(Editor.Model.IModel));
            this.useVideo = null;
            manual.visible = false;
            return buildLens({ pluginSystem: this.pluginSystem, model, fs, say }, { ...this.job, name: name.text });
        })));
        this.connections.push(manual.onClick.connect(() => {
            if (this.busy || !this.useVideo) return;
            const path = file('Choose the video you recorded', '*.mp4')();
            if (path && !path.isEmpty) run(() => this.useVideo(path));
        }));
        return root;
    }

    deinit() {
        this.connections.forEach((c) => c?.disconnect());
        this.connections = [];
    }
}
