package com.whichonespink.rtg.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.neoforged.fml.ModList;

import com.whichonespink.rtg.platform.Contributor;
import com.whichonespink.rtg.platform.ContributorDiscovery;

/**
 * Discovers contributor class names from each mod's properties in neoforge.mods.toml.
 * Names use the shared rtg-placement, rtg-decorations and rtg-definitions keys. Instances are lazy and reused.
 */
public final class NeoForgeContributorDiscovery implements ContributorDiscovery {

    private final List<Entry> entries = new ArrayList<>();

    @Override
    public synchronized <T> List<Contributor<T>> discover(String key, Class<T> type) {

        var result = new ArrayList<Contributor<T>>();
        for (var mod : ModList.get().getMods()) {
            Object property = mod.getModProperties().get(key);
            if (property == null) {
                continue;
            }

            if (!(property instanceof List<?> names)) {
                throw new IllegalArgumentException(mod.getModId() + " " + key + " must be a list of class names");
            }

            for (Object name : names) {
                if (!(name instanceof String className) || className.isBlank()) {
                    throw new IllegalArgumentException(mod.getModId() + " " + key + " contains an invalid class name");
                }

                Entry entry = entry(mod.getModId(), key, className);
                result.add(new Contributor<>(mod.getModId(), new TypedFactory<>(type, entry)));
            }
        }

        return List.copyOf(result);
    }

    private Entry entry(String mod, String key, String name) {

        for (Entry entry : entries) {
            if (entry.mod.equals(mod) && entry.key.equals(key) && entry.name.equals(name)) {
                return entry;
            }
        }

        Entry entry = new Entry(mod, key, name);
        entries.add(entry);
        return entry;
    }

    private static final class Entry {

        private final String mod;
        private final String key;
        private final String name;
        private Object instance;

        private Entry(String mod, String key, String name) {

            this.mod = mod;
            this.key = key;
            this.name = name;
        }

        private synchronized Object get() {

            if (instance == null) {
                try {
                    instance = Class.forName(name, true, NeoForgeContributorDiscovery.class.getClassLoader())
                        .getConstructor().newInstance();
                }
                catch (ReflectiveOperationException exception) {
                    throw new IllegalStateException("Cannot load " + mod + " " + key + " contributor " + name,
                        exception);
                }
            }

            return instance;
        }
    }

    private record TypedFactory<T>(Class<T> type, Entry entry) implements Supplier<T> {

        @Override
        public T get() {

            return type.cast(entry.get());
        }
    }
}
