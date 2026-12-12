package fr.enorart.planb.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import fr.enorart.planb.R
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Texte précédé d'une coche (lieu choisi, train vérifié). */
@Composable
internal fun CheckedLabel(text: String, color: Color = Color.Unspecified, style: TextStyle = LocalTextStyle.current) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xxs)) {
        Icon(
            painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = if (color == Color.Unspecified) LocalContentColor.current else color,
            modifier = Modifier.size(PlanBTheme.spacing.screen),
        )
        Text(text, color = color, style = style)
    }
}
