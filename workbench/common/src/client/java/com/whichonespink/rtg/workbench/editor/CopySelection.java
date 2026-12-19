package com.whichonespink.rtg.workbench.editor;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Keeps the source order even when entries are selected out of order.
 */
public final class CopySelection {

    private final BitSet selected = new BitSet();
    private final int size;
    private final WorkbenchEditorView view;
    private boolean append;

    public CopySelection(WorkbenchEditorView view, int size, boolean append) {

        this.view = view;
        this.size = size;
        this.append = append;
        selected.set(0, size);
    }

    public boolean append() {

        return append;
    }

    public int count() {

        return selected.cardinality();
    }

    public <T> List<T> collect(List<T> source) {

        List<T> result = new ArrayList<>();
        for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
            result.add(source.get(i));
        }

        return result;
    }

    public boolean preview(List<String> names, int existing, int limit) {

        int total = count();
        if (append) {
            total += existing;
        }

        view.row(append ? "Mode: Append" : "Mode: Replace", this::mode);
        view.note(count() + " selected. The destination will contain " + total + " of " + limit + " entries.");
        view.row("Select all", this::all);
        view.row("Select none", this::none);
        for (int i = 0; i < size; i++) {
            String mark = selected.get(i) ? "[x] " : "[ ] ";
            view.row(mark + (i + 1) + ". " + names.get(i), new Toggle(i));
        }

        if (count() > 0) {
            String order = String.join(", ", collect(names));
            if (append && existing > 0) {
                view.note("Keep the first " + existing + " entries, then add " + order);
            }
            else {
                view.note("New order / " + order);
            }
        }

        if (total > limit) {
            view.note("Select fewer entries or replace the existing list.");
        }

        return count() > 0 && total <= limit;
    }

    private void mode() {

        append = !append;
        view.rebuildEditor();
    }

    private void all() {

        selected.set(0, size);
        view.rebuildEditor();
    }

    private void none() {

        selected.clear();
        view.rebuildEditor();
    }

    private final class Toggle implements Runnable {

        private final int index;

        Toggle(int index) {

            this.index = index;
        }

        @Override
        public void run() {

            selected.flip(index);
            view.rebuildEditor();
        }
    }
}
