package com.whichonespink.rtg.workbench.editor;

record WorkbenchLayout(int navigation, int editor, int actions, int biomeWidth) {

    static WorkbenchLayout measure(int width, boolean decorations) {

        return measure(width, decorations, 0, 0);
    }

    static WorkbenchLayout measure(int width, boolean decorations, int sidebar, int details) {

        int navigation = Math.clamp(width / 6, 105, 156);
        if (sidebar > 0) {
            navigation = Math.clamp(sidebar, 105, Math.max(105, width / 3));
        }

        int editor = width - navigation - 30;
        int actions = 0;
        if (decorations && editor >= 300) {
            actions = Math.clamp(editor * 29 / 100, 112, 380);
            if (details > 0) {
                actions = Math.clamp(details, 112, Math.min(editor - 188, editor / 2));
            }

            editor -= actions + 20;
        }

        return new WorkbenchLayout(navigation, editor, actions, Math.clamp(width / 3, 148, 220));
    }
}
