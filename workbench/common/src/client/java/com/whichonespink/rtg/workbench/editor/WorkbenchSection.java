package com.whichonespink.rtg.workbench.editor;

/**
 * Identifies Workbench sections and their display labels.
 *
 * <p>Section names are stored in view preferences. The tree, flora and other decoration entries
 * share the decoration editor while retaining their own navigation identities.</p>
 */
public enum WorkbenchSection {

    WORLD("World"), BIOME_MAP("Biome Map"), TERRAIN("Terrain"), SIMPLEX("OpenSimplex"), MOUNTAINS(
        "Surface defaults"), GLOBAL_COLOURS("Colour defaults"), TREE_NURSERY("Tree Nursery"), PLACEMENT(
        "Biome setup"), REGIONS("Regional variants"), SURFACE(
        "Surface"), COLOURS("Biome colours"),
    DECORATIONS("Recipe"), INHERITED("Inherited"), DEPOSITS("Ores / deposits"), TREES("Trees"), FLORA(
        "Flora"), FAUNA("Fauna"), OTHER("Other decorations"),
    TOOLS("Tools"), WAYPOINTS("Waypoints");
    final String label;

    WorkbenchSection(String label) {

        this.label = label;
    }

    public WorkbenchSection editorSection() {

        if (this == TREES || this == FLORA || this == OTHER) {
            return DECORATIONS;
        }

        return this;
    }
}
