package com.whichonespink.rtg.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.resource.JarContentsPackResources;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;

import com.whichonespink.rtg.platform.BuiltinPackRegistration;

/**
 * Registers bundled packs at repository creation, keeping saved pack IDs identical on both loaders.
 */
public final class NeoForgeBuiltinPackRegistration implements BuiltinPackRegistration {

    private static final List<BundledPack> PACKS = new ArrayList<>();

    @Override
    public boolean optionalDataPack(Identifier id, Component title) {

        return register(id, title, PackType.SERVER_DATA, false);
    }

    @Override
    public boolean requiredResourcePack(Identifier id, Component title) {

        return register(id, title, PackType.CLIENT_RESOURCES, true);
    }

    private static boolean register(Identifier id, Component title, PackType type, boolean required) {

        String path = "resourcepacks/" + id.getPath();
        if (NeoForgeBuiltinPackRegistration.class.getResource("/" + path + "/pack.mcmeta") == null) {
            return false;
        }

        PACKS.add(new BundledPack(id, title, path, type, required));
        return true;
    }

    static void addPacks(AddPackFindersEvent event) {

        for (BundledPack pack : PACKS) {
            if (pack.type == event.getPackType()) {
                event.addRepositorySource(pack);
            }
        }
    }

    private record BundledPack(Identifier id, Component title, String path, PackType type, boolean required)
        implements RepositorySource {

        @Override
        public void loadPacks(Consumer<Pack> consumer) {

            var mod = ModList.get().getModContainerById("rtg").orElseThrow().getModInfo();
            var supplier = new JarContentsPackResources.JarContentsResourcesSupplier(
                mod.getOwningFile().getFile().getContents(), path);
            var location = new PackLocationInfo(id.toString(), title,
                PackSource.create(PackSource.BUILT_IN::decorate, required), Optional.empty());
            Pack pack = Pack.readMetaAndCreate(location, supplier, type,
                new PackSelectionConfig(required, Pack.Position.TOP, false));
            if (pack == null) {
                throw new IllegalStateException("Cannot read RTG bundled pack " + id);
            }

            consumer.accept(pack);
        }
    }
}
