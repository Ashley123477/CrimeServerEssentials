package uk.co.crimecraft.crimeserveressentials.licence;

import com.google.gson.*;
import java.nio.file.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class LicenceSettingsTest {
    @TempDir Path directory;
    @Test void createsDefaultFourPressPolicyAndDoesNotOverwriteEdits() throws Exception {
        var file = directory.resolve("crime/licences.json"); var settings = LicenceSettings.load(file);
        assertTrue(settings.enabled()); assertEquals("crimeserveressentials.licence.ae2_processors", settings.licences().get("ae2_processors"));
        assertEquals(4, settings.rules().getFirst().inputs().size());
        var text = Files.readString(file).replace("\"enabled\": true", "\"enabled\": false"); Files.writeString(file, text);
        assertFalse(LicenceSettings.load(file).enabled()); assertEquals(text, Files.readString(file));
    }
    @Test void rejectsMisspelledFieldsUnknownLicencesAndUnsupportedAdapters() {
        for (var text : new String[]{LicenceSettings.DEFAULT.replace("\"inputs\"", "\"input\""),
                LicenceSettings.DEFAULT.replace("\"licence\": \"ae2_processors\"", "\"licence\": \"typo\""),
                LicenceSettings.DEFAULT.replace("\"adapter\": \"ae2:inscriber\"", "\"adapter\": \"unknown:machine\""),
                LicenceSettings.DEFAULT.replace("\"adapter\": \"ae2:inscriber\"", "\"adapter\": \"crimeserveressentials:block_entity_tick\"")})
            assertThrows(IllegalArgumentException.class, () -> LicenceSettings.parse(JsonParser.parseString(text).getAsJsonObject()));
    }
    @Test void rejectsMalformedReloadAndLeavesExistingPolicyUsable() throws Exception {
        var file = directory.resolve("licences.json"); var settings = LicenceSettings.load(file); Files.writeString(file, "{");
        assertThrows(java.io.IOException.class, () -> LicenceSettings.load(file)); assertEquals(1, settings.rules().size());
    }
    @Test void supportsAdditionalLicencesTagsAndWholeMachineRules() {
        var json = JsonParser.parseString(LicenceSettings.DEFAULT).getAsJsonObject();
        json.getAsJsonObject("licences").addProperty("smelting", "test.licence.smelting");
        json.getAsJsonArray("rules").add(JsonParser.parseString("""
            {"id":"furnaces","adapter":"crimeserveressentials:block_entity_tick","licence":"smelting","machines":["#test:furnaces"]}
            """));
        var settings = LicenceSettings.parse(json); assertEquals(2, settings.licences().size());
        assertTrue(settings.rules().get(1).machines().getFirst().tag());
    }
}
