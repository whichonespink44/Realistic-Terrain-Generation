package com.whichonespink.rtg.workbench.nursery;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;

/**
 * Display names are separate from the identifiers stored in tree recipes.
 */
public final class TreeCatalogue {

    public record Entry(TreeType tree, String name, String friendlyName) {

        public boolean matches(String query) {

            String search = query.strip().toLowerCase(Locale.ROOT);
            return name.toLowerCase(Locale.ROOT).contains(search)
                || friendlyName.toLowerCase(Locale.ROOT).contains(search);
        }
    }

    public static List<Entry> entries(String query) {

        List<Entry> result = new ArrayList<>();
        for (TreeType tree : TreeType.values()) {
            var names = TreeNames.get(tree);
            Entry entry = new Entry(tree, names.primary(), names.friendly());
            if (entry.matches(query)) {
                result.add(entry);
            }
        }

        result.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Entry::friendlyName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Entry::tree));
        return List.copyOf(result);
    }

    private TreeCatalogue() {

    }
}
