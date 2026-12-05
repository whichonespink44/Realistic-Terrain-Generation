package com.whichonespink.rtg.tools;

import java.util.List;

import com.whichonespink.rtg.platform.Contributor;
import com.whichonespink.rtg.platform.ContributorDiscovery;

/**
 * Source defaults exclude optional installed-mod contributions.
 */
public final class DefaultsContributors implements ContributorDiscovery {

    @Override
    public <T> List<Contributor<T>> discover(String key, Class<T> type) {

        return List.of();
    }
}
