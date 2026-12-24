package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import java.time.LocalDate

/** A date being typed. */
data class DateText(val day: String = "", val month: String = "", val year: String = "") {
    val empty get() = day.isBlank() && month.isBlank() && year.isBlank()
    val date: LocalDate? get() = try {
        val y = year.toInt()
        if (y !in 1900..2199) null else LocalDate.of(y, month.toInt(), day.toInt())
    } catch (e: NumberFormatException) {
        null
    } catch (e: java.time.DateTimeException) {
        null
    }

    fun write() = "$day/$month/$year"

    companion object {
        fun of(d: LocalDate?) = if (d == null) DateText() else DateText(d.dayOfMonth.toString(), d.monthValue.toString(), d.year.toString())
        fun read(s: String) = s.split('/').let { DateText(it.getOrElse(0) { "" }, it.getOrElse(1) { "" }, it.getOrElse(2) { "" }) }
    }
}

/** Day, month and year as three number fields: quicker than paging a calendar, and easy with a screen reader. */
@Composable
fun DateField(label: String, value: DateText, onChange: (DateText) -> Unit, error: String? = null, help: String? = null) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = Type.label)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(stringResource(R.string.day), value.day, { t -> onChange(value.copy(day = t.filter(Char::isDigit))) }, Modifier.weight(1f), max = 2, keyboard = KeyboardType.Number)
            Field(stringResource(R.string.month), value.month, { t -> onChange(value.copy(month = t.filter(Char::isDigit))) }, Modifier.weight(1f), max = 2, keyboard = KeyboardType.Number)
            Field(stringResource(R.string.year), value.year, { t -> onChange(value.copy(year = t.filter(Char::isDigit))) }, Modifier.weight(1.4f), max = 4, keyboard = KeyboardType.Number)
        }
        if (error != null) Text(error, style = Type.small, color = p.red) else if (help != null) Text(help, style = Type.small, color = p.muted)
    }
}
