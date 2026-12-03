package com.whichonespink.rtg.platform;

import java.util.List;

/**
 * Finds contributors without creating them or applying registration policy.
 *
 * <p>The returned order is the loader's discovery order. Each caller owns sorting, duplicate checks,
 * instantiation timing and the lifetime of its registrar.</p>
 */
public interface ContributorDiscovery {

    <T> List<Contributor<T>> discover(String key, Class<T> type);
}
