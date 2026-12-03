package example.rtg;

import java.util.List;

import com.google.gson.JsonParser;

import com.whichonespink.rtg.api.definition.DefinitionContributor;
import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionSink;

/**
 * Adds eligibility for an already registered biome; it does not register a Minecraft biome.
 */
public final class ForestPlacement implements DefinitionContributor {

    @Override
    public void contribute(DefinitionSink definitions) {

        var group = JsonParser.parseString("""
            {"id":"rtg_example:forest_host","priority":1,"when":[
              {"signal":"temperature","operator":"gt","value":0.1},
              {"signal":"humidity","operator":"gt","value":0.2}],
             "candidates":[{"biome":"minecraft:forest","family":"U","priority":1,"when":[]}]}
            """);
        definitions.submit("rtg_example:forest_host", List.of(new DefinitionEdit(DefinitionEdit.Action.ADD,
            new DefinitionKey("rtg:placement", "rtg:woodland_hosts"),
            "/groups/@rtg_example:forest_host", group, null)));
    }
}
