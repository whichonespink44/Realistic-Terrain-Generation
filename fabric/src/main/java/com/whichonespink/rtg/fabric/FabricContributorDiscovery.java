package com.whichonespink.rtg.fabric;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.platform.Contributor;
import com.whichonespink.rtg.platform.ContributorDiscovery;

/**
 * Wraps Fabric entrypoint containers without instantiating their contributors.
 *
 * <p>Container order and lazy entrypoint lookup are preserved. Fabric still owns instance caching,
 * language adapters and errors raised while constructing an entrypoint.</p>
 */
public final class FabricContributorDiscovery implements ContributorDiscovery {

    @Override
    public <T> List<Contributor<T>> discover(String key, Class<T> type) {

        var result = new ArrayList<Contributor<T>>();
        for (var entry : FabricLoader.getInstance().getEntrypointContainers(key, type)) {
            result.add(new Contributor<>(entry.getProvider().getMetadata().getId(), entry::getEntrypoint));
        }

        return List.copyOf(result);
    }
}
