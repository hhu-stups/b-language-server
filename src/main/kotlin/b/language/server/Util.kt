package b.language.server

import b.language.server.dataStorage.Settings
import com.google.gson.Gson
import com.google.gson.JsonObject

/**
 * Takes a JSON and tries to cast it into a settings objects
 * @param json the JSON object
 * @return the settings object; missing settings have their default value
 */
fun castJsonToSetting(json : JsonObject) : Settings {
    (val strictChecks, val wdChecks, val performanceHints, val probHome, val debugMode) = Settings()
    return Settings(
            wdChecks = Gson().fromJson(json.get("wdChecks"), Boolean::class.java) ?: wdChecks,
            strictChecks = Gson().fromJson(json.get("strictChecks"), Boolean::class.java) ?: strictChecks,
            performanceHints = Gson().fromJson(json.get("performanceHints"), Boolean::class.java) ?: performanceHints,
            probHome = Gson().fromJson(json.get("proBHome"), String::class.java) ?: probHome,
            debugMode = Gson().fromJson(json.get("debugMode"), Boolean::class.java) ?: debugMode
    )
}
