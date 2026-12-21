package com.example.emergencysupport.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.SafetyAmber

/** Ресурс із перемикачем «є / треба підготувати»; уся картка клікабельна. */
@Composable
fun ResourceToggleCard(title: String, checked: Boolean, onCheckedChange: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = if (checked) Color(0xFF15302E) else CardDark,
        onClick = onCheckedChange
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (checked) "✓ Готово до використання" else "Ще треба підготувати",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (checked) SafeMint else SafetyAmber
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = { onCheckedChange() },
                colors = SwitchDefaults.colors(checkedTrackColor = SafeMint, checkedThumbColor = MidnightNavy)
            )
        }
    }
}
