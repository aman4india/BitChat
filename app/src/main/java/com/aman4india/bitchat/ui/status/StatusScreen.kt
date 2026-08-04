package com.aman4india.bitchat.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class StatusItem(
    val author: String,
    val text: String,
    val postedAt: String
)

@Composable
fun StatusScreen(onBack: () -> Unit) {
    val statuses = listOf(
        StatusItem(author = "Aman", text = "Testing mesh mode today", postedAt = "10m ago"),
        StatusItem(author = "Priya", text = "Offline and still chatting", postedAt = "35m ago"),
        StatusItem(author = "Dev Team", text = "P2P beta is live", postedAt = "1h ago")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text(text = "Status", style = MaterialTheme.typography.headlineSmall)

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(statuses) { status ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(text = status.author, style = MaterialTheme.typography.titleMedium)
                        Text(text = status.text, style = MaterialTheme.typography.bodyMedium)
                        Text(text = status.postedAt, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

