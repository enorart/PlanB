package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Champ de saisie Plan B (une ligne) : rayon `segment`, bord `outline`, texte `body`. */
@Composable
fun PlanBTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    supportingText: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val c = PlanBTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        enabled = enabled,
        singleLine = true,
        supportingText = supportingText,
        trailingIcon = trailingIcon,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        textStyle = PlanBTheme.typography.body,
        shape = PlanBTheme.shapes.segment,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.surface,
            unfocusedContainerColor = c.surface,
            disabledContainerColor = c.surfaceMuted,
            unfocusedBorderColor = c.outline,
        ),
    )
}

@Preview(name = "Clair")
@Composable
private fun TextFieldPreviewLight() = TextFieldPreview(false)

@Preview(name = "Sombre")
@Composable
private fun TextFieldPreviewDark() = TextFieldPreview(true)

@Composable
private fun TextFieldPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBTextField("Saint-Lazare", onValueChange = {}, label = "Départ")
    PlanBTextField("", onValueChange = {}, label = "Nom de l'option", placeholder = "Nom automatique : les lignes")
}
