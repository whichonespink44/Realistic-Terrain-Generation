package com.whichonespink.rtg.platform;

import java.util.List;
import java.util.ServiceLoader;

/**
 * Connects shared registration code to the current loader's contributor discovery.
 *
 * <p>The discovery adapter is loaded lazily, but contributor lists and instances aren't cached here.
 * Placement, decorations and world definitions retain their own initialization and reload lifetimes.</p>
 */
public final class RtgContributors {

    public static <T> List<Contributor<T>> discover(String key, Class<T> type) {

        return Holder.DISCOVERY.discover(key, type);
    }

    private static final class Holder {

        private static final ContributorDiscovery DISCOVERY = load();

        private static ContributorDiscovery load() {

            var providers = ServiceLoader.load(ContributorDiscovery.class,
                ContributorDiscovery.class.getClassLoader()).iterator();
            if (!providers.hasNext()) {
                throw new IllegalStateException("RTG requires a contributor discovery provider");
            }

            var discovery = providers.next();
            if (providers.hasNext()) {
                throw new IllegalStateException("Multiple RTG contributor discovery providers found");
            }

            return discovery;
        }
    }

    private RtgContributors() {

    }
}
