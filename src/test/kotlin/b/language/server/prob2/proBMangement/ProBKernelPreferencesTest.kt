package b.language.server.prob2.proBMangement

import b.language.server.dataStorage.ProBSettings
import b.language.server.proBManagement.prob.ProBKernel
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ProBKernelPreferencesTest {

    @Test
    fun strictChecksAndPerformanceHintsAreMappedToTheirPreferences() {
        assertEquals(
            mapOf("STRICT_CLASH_CHECKING" to "TRUE", "TYPE_CHECK_DEFINITIONS" to "TRUE", "PERFORMANCE_INFO" to "FALSE"),
            ProBKernel.prepareAdditionalSettings(ProBSettings(wdChecks = false, strictChecks = true, performanceHints = false)))
        assertEquals(
            mapOf("STRICT_CLASH_CHECKING" to "FALSE", "TYPE_CHECK_DEFINITIONS" to "FALSE", "PERFORMANCE_INFO" to "TRUE"),
            ProBKernel.prepareAdditionalSettings(ProBSettings(wdChecks = true, strictChecks = false, performanceHints = true)))
    }
}
