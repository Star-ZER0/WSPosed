package org.lsposed.manager.ui.screens

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.lsposed.manager.BuildConfig
import org.lsposed.manager.R
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.WearActionButton
import org.lsposed.manager.ui.components.WearBadge
import org.lsposed.manager.ui.components.WearIconAction
import org.lsposed.manager.ui.components.WearIconButtonGroup
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearScaledItem
import org.lsposed.manager.ui.components.WearSettingsTextFieldWidget
import org.lsposed.manager.ui.components.uiStrings
import org.lsposed.manager.ui.components.wearGroupGap

@Composable
internal fun AboutScreen(services: UiServices, back: () -> Unit, reportEnabled: Boolean, onReport: (String) -> Unit) {
    val s = uiStrings()
    val theme = LocalContext.current.theme
    val resources = LocalResources.current
    val iconSize = 80.dp
    val px = with(LocalDensity.current) { iconSize.roundToPx() }
    val icon = remember(resources, LocalConfiguration.current, px) {
        requireNotNull(resources.getDrawable(R.drawable.ic_launcher, theme)).toBitmap(px, px).asImageBitmap()
    }
    var report by rememberSaveable { mutableStateOf(false) }
    val description = rememberTextFieldState()
    androidx.compose.foundation.layout.Box(Modifier.imePadding()) {
        WearList(pageTitle = s(R.string.ui_about), onBack = back, tonalFooter = true) { spec ->
            item("icon") { WearScaledItem(spec) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(icon, contentDescription = null, modifier = Modifier.size(iconSize))
                }
            } }
            item("identity", contentType = "identity") { WearScaledItem(spec) {
                val colors = MaterialTheme.colorScheme
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s(R.string.app_name), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge,
                        color = colors.primary, fontWeight = FontWeight.Bold)
                    WearBadge(
                        "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        containerColor = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                        horizontalPadding = 8.dp,
                    )
                    Text(Build.MODEL, Modifier.padding(top = 2.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant)
                }
            } }
            wearGroupGap("identity-gap")
            item("about-actions", contentType = "button-group") {
                WearIconButtonGroup(
                    spec = spec,
                    actions = listOf(
                        WearIconAction(Icons.Rounded.Group, s(R.string.ui_telegram), { services.openLink("https://t.me/WSPosed") }, primary = true),
                        WearIconAction(Icons.Rounded.BugReport, s(R.string.ui_report), { report = !report }),
                    ),
                )
            }
            if (report) {
                item("description") { WearSettingsTextFieldWidget(spec, s(R.string.ui_problem_description), description,
                    multiline = true, placeholder = s(R.string.ui_problem_description_hint)) }
                item("submit-report") { WearActionButton(spec, Icons.AutoMirrored.Rounded.Send, s(R.string.ui_send_report), { onReport(description.text.toString().trim()) },
                    secondaryText = s(R.string.ui_report_logs_help), enabled = reportEnabled && description.text.isNotBlank()) }
            }
        }
    }
}
