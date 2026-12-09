package b.language.server

import b.language.server.dataStorage.Settings
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class UtilTest {

    @Test
    fun settingsAreMappedByName() {
        val json = JsonParser.parseString("""
            {"wdChecks": false, "strictChecks": true, "performanceHints": false, "proBHome": "/opt/prob", "debugMode": true}
        """).asJsonObject
        assertEquals(Settings(strictChecks = true, wdChecks = false, performanceHints = false, probHome = "/opt/prob",
            debugMode = true), castJsonToSetting(json))
    }

    @Test
    fun missingSettingsHaveTheirDefaultValues() {
        assertEquals(Settings(), castJsonToSetting(JsonObject()))
        assertEquals(Settings(wdChecks = false),
            castJsonToSetting(JsonParser.parseString("""{"wdChecks": false, "debugMode": null}""").asJsonObject))
    }
}
