package pl.hejtownik.designsystem.text

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlin.math.abs

enum class PolishPluralForm { One, Few, Many }

object PolishPlural {
    fun form(count: Int): PolishPluralForm {
        val n = abs(count)
        if (n == 1) return PolishPluralForm.One
        val mod10 = n % 10
        val mod100 = n % 100
        return if (mod10 in 2..4 && mod100 !in 12..14) PolishPluralForm.Few else PolishPluralForm.Many
    }

    fun pick(count: Int, one: String, few: String, many: String): String = when (form(count)) {
        PolishPluralForm.One -> one
        PolishPluralForm.Few -> few
        PolishPluralForm.Many -> many
    }
}

@Composable
fun polishPluralString(count: Int, @StringRes one: Int, @StringRes few: Int, @StringRes many: Int): String {
    val resId = when (PolishPlural.form(count)) {
        PolishPluralForm.One -> one
        PolishPluralForm.Few -> few
        PolishPluralForm.Many -> many
    }
    return stringResource(resId, count.toString())
}
