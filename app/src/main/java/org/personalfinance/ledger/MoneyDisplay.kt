package org.personalfinance.ledger

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.math.BigInteger

internal fun displayPkr(amount: Long): String = groupAmount(formatPkr(amount)).first
internal fun displayPkr(amount: BigInteger): String = groupAmount(decimal(amount)).first

private val editableMoney = Regex("[+-]?[0-9]*(\\.[0-9]*)?")

internal val moneyGrouping = VisualTransformation { input ->
    val raw = input.text
    if (!raw.matches(editableMoney)) {
        TransformedText(input, OffsetMapping.Identity)
    } else {
        val (grouped, commas) = groupAmount(raw)
        TransformedText(AnnotatedString(grouped), object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + commas.count { it < offset }

            override fun transformedToOriginal(offset: Int): Int =
                offset - commas.withIndex().count { (index, original) -> original + index < offset }
        })
    }
}

private fun groupAmount(raw: String): Pair<String, List<Int>> {
    val start = if (raw.startsWith('-') || raw.startsWith('+')) 1 else 0
    val end = raw.indexOf('.').takeIf { it >= 0 } ?: raw.length
    val commas = (start + 1 until end).filter { (end - it) % 3 == 0 }
    val grouped = buildString {
        raw.forEachIndexed { index, character ->
            if (index in commas) append(',')
            append(character)
        }
    }
    return grouped to commas
}
