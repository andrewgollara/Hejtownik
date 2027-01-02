package pl.hejtownik.android.automation

import androidx.compose.runtime.Composable
import org.koin.core.Koin
import org.koin.core.module.Module

fun questAutomationModules(): List<Module> = emptyList()

@Suppress("UNUSED_PARAMETER")
fun startQuestAutomation(koin: Koin) = Unit

fun questAutomationAvailable(): Boolean = false

@Composable
@Suppress("UNUSED_PARAMETER")
fun QuestAutomationEliteRow(onOpen: () -> Unit) = Unit

@Composable
@Suppress("UNUSED_PARAMETER")
fun QuestAutomationScreen(onBack: () -> Unit) = Unit

@Composable
@Suppress("UNUSED_PARAMETER")
fun QuestAutomationStatusLine(onOpen: () -> Unit) = Unit
