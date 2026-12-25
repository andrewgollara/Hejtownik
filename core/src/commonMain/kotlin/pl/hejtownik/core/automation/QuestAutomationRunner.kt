package pl.hejtownik.core.automation

import kotlin.time.Clock
import kotlin.time.Duration

data class RunEnd(val outcome: AutomationStep, val acted: Int)

class QuestAutomationRunner(private val engine: QuestAutomationEngine, private val clock: Clock) {

    suspend fun run(active: () -> Boolean, sleep: suspend (Duration) -> Unit, budget: Duration? = null): RunEnd {
        val began = clock.now()
        var acted = 0
        while (true) {
            if (!active()) return RunEnd(AutomationStep.Inactive, acted)
            val step = engine.step()
            if (step !is AutomationStep.Acted) return RunEnd(step, acted)
            acted++
            if (budget != null && (clock.now() - began) + step.nextIn > budget) return RunEnd(AutomationStep.Waiting(WaitReason.Budget, step.nextIn), acted)
            sleep(step.nextIn)
        }
    }
}
