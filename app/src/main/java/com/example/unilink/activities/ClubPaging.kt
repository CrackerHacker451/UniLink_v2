package com.example.unilink.activities

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.AggregateField
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query

internal fun Query.serverCount(): Task<Long> =
    count().get(AggregateSource.SERVER).onSuccessTask { Tasks.forResult(it.count) }

internal fun Query.serverSum(field: String): Task<Long> {
    val sum = AggregateField.sum(field)
    return aggregate(sum).get(AggregateSource.SERVER).onSuccessTask {
        Tasks.forResult((it.get(sum) as Number).toLong())
    }
}

// Never mix results from different requests, or substitute partial offline rows for totals.
internal data class ClubTotals(val values: List<Long>? = null, val error: String? = null, val refresh: () -> Unit = {})

@Composable
internal fun serverTotals(vararg keys: Any?, requests: () -> List<Task<Long>>): ClubTotals {
    var attempt by remember(*keys) { mutableIntStateOf(0) }
    var state by remember(*keys, attempt) { mutableStateOf(ClubTotals()) }
    DisposableEffect(*keys, attempt) {
        var active = true
        val tasks = requests()
        Tasks.whenAll(tasks).addOnCompleteListener {
            if (active) {
                val failed = tasks.firstOrNull { task -> !task.isSuccessful }
                state = if (failed == null) ClubTotals(tasks.map { task -> task.result })
                else ClubTotals(error = clubError(failed.exception))
            }
        }
        onDispose { active = false }
    }
    return state.copy(refresh = { attempt++ })
}

@Composable
internal fun TotalsStatus(totals: ClubTotals, label: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(totals.error ?: if (totals.values == null) "Checking totals…" else label,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
            color = if (totals.error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
        IconButton(onClick = totals.refresh) { Icon(Icons.Default.Refresh, "Refresh totals") }
    }
}

// A document cursor preserves the document ID tie-breaker when many writes share a timestamp.
// Only one page has a listener. The extra row tells us whether Next is available.
@Composable
internal fun pagedRows(query: Query?, size: Int = 30): ClubRows {
    var cursors by remember(query, size) { mutableStateOf(emptyList<DocumentSnapshot>()) }
    val page = remember(query, size, cursors) {
        val cursor = cursors.lastOrNull()
        (if (cursor == null) query else query?.startAfter(cursor))?.limit(size + 1L)
    }
    val result = observeRows(page)
    val docs = result.docs.take(size)
    val more = !result.cached && result.docs.size > size && docs.none { it.metadata.hasPendingWrites() }
    return result.copy(docs = docs, page = cursors.size + 1, controls = {
        if (!result.loading && result.error == null && query != null) {
            if (!result.cached) {
                val count = serverTotals(query, result.docs) { listOf(query.serverCount()) }
                TotalsStatus(count, "Page " + (cursors.size + 1) + " · " + docs.size +
                    " loaded of " + count.values?.firstOrNull())
            } else Text("Offline · " + docs.size + " cached", style = MaterialTheme.typography.bodySmall)
        }
        if (cursors.isNotEmpty() || more) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = cursors.isNotEmpty(), onClick = { cursors = cursors.dropLast(1) }) { Text("Previous") }
                TextButton(enabled = more, onClick = { cursors = cursors + docs.last() }) { Text("Next") }
            }
        }
    })
}
