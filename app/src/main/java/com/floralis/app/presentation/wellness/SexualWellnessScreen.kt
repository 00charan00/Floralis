package com.floralis.app.presentation.wellness

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.floralis.app.ui.components.FloralCard
import com.floralis.app.ui.components.FloralTopBar

/** Short, offline information on pregnancy, periods and safer sex. Nothing here is logged or stored. */
@Composable
fun SexualWellnessScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FloralTopBar("Pregnancy & safer sex", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Text("General information, not medical advice.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            WellnessContent.sections.forEach { s ->
                item {
                    FloralCard {
                        Text(s.title, style = MaterialTheme.typography.titleMedium)
                        s.points.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
                    }
                }
            }
            item {
                Text("Sources", style = MaterialTheme.typography.labelLarge)
                WellnessContent.references.forEach { Text("• $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
