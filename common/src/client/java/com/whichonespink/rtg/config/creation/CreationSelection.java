package com.whichonespink.rtg.config.creation;

import java.util.Map;

import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.GenerationPolicies;

/**
 * Exposes the RTG creation settings held by a CreateWorldScreen.
 *
 * <p>WorldCreationMixin supplies the storage and initial values. CreationSettingsScreen edits a local copy
 * and writes it back only when Done is pressed. These values belong to the world being created, rather than
 * the global defaults used to initialise future worlds.
 */
public interface CreationSelection {

    GenerationPolicies rtg$generation();

    void rtg$generation(GenerationPolicies policies);

    Map<String, String> rtg$addons();

    void rtg$addons(Map<String, String> settings);

    CreationSettings rtg$creation();

    void rtg$creation(CreationSettings settings);
}
