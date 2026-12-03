package com.whichonespink.rtg.tools;

import java.util.List;

import com.whichonespink.rtg.platform.Contributor;
import com.whichonespink.rtg.platform.ContributorDiscovery;

/**
 * Keeps implicit baseline initialization free of installed-mod contributions during reference export.
 * Optional reference views apply their contributors explicitly.
 */
public final class ReferenceContributors implements ContributorDiscovery {

    @Override
    public <T> List<Contributor<T>> discover(String key, Class<T> type) {

        return List.of();
    }
}
