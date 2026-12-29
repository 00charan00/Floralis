package com.floralis.app.presentation.wellness

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.floralis.app.ui.components.FloralCard
import com.floralis.app.ui.components.FloralTopBar
import com.floralis.app.ui.components.SafeDayText
import com.floralis.app.ui.components.SectionTitle

/** Local, offline education: pregnancy and periods, safer sex, STIs, consent. Nothing here is logged or stored. */
@Composable
fun SexualWellnessScreen(onBack: () -> Unit) {
    var open by remember { mutableStateOf(setOf<Int>()) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FloralTopBar("Pregnancy & safer sex", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Text("General information, not medical advice. For personal advice, talk to a doctor, nurse or pharmacist.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            WellnessContent.sections.forEach { s ->
                item {
                    FloralCard {
                        Text(s.title, style = MaterialTheme.typography.titleMedium)
                        s.intro?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
                        s.points.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
                    }
                }
            }
            item { SectionTitle("Common questions") }
            WellnessContent.faqs.forEachIndexed { i, f ->
                item {
                    FloralCard(onClick = { open = if (i in open) open - i else open + i }) {
                        Text(f.question, style = MaterialTheme.typography.titleSmall)
                        if (i in open) Text(f.answer, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                        else Text("Tap to read the answer", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            item {
                FloralCard {
                    Text("About the fertile window estimate", style = MaterialTheme.typography.titleMedium)
                    Text(SafeDayText.DISCLAIMER, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
            item {
                Text("Sources", style = MaterialTheme.typography.labelLarge)
                WellnessContent.references.forEach { Text("• $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("All content is stored in the app. Floralis never connects to the internet.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}
