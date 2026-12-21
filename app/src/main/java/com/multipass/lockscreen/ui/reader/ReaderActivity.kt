package com.multipass.lockscreen.ui.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.multipass.lockscreen.data.Book
import com.multipass.lockscreen.data.BookStore
import com.multipass.lockscreen.ui.theme.MultiPassTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The reading room: something better to do while the phone is resting.
 *
 * The guard never blocks this activity — it lives inside MultiPass's own
 * package, which the guard always leaves alone. Open it from the block
 * screen during a lockdown, or from Settings any time.
 */
class ReaderActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MultiPassTheme {
                androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                    ReaderApp()
                }
            }
        }
    }
}

@Composable
private fun ReaderApp() {
    val context = LocalContext.current
    val store = remember { BookStore(context.applicationContext) }
    var reload by remember { mutableStateOf(0) }
    var reading by remember { mutableStateOf<Book?>(null) }

    val pickBook =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                store.import(uri)
                reload++
            }
        }

    val book = reading
    if (book == null) {
        LibraryScreen(
            store = store,
            reload = reload,
            onRead = { reading = it },
            onRemove = {
                store.remove(it)
                reload++
            },
            onAdd = { pickBook.launch(arrayOf("text/plain", "text/*")) },
        )
    } else {
        ReaderScreen(store = store, book = book, onBack = { reading = null })
    }
}

@Composable
private fun LibraryScreen(
    store: BookStore,
    reload: Int,
    onRead: (Book) -> Unit,
    onRemove: (Book) -> Unit,
    onAdd: () -> Unit,
) {
    val books = remember(reload) { store.all() }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text(
            "The reading room",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 26.dp),
        )
        Text(
            "Reading beats the feed. Two short works ship with MultiPass, " +
                "and you can add any plain-text book you own.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        OutlinedButton(onClick = onAdd) { Text("Add a book (.txt)") }
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (books.isEmpty()) {
                item {
                    Text(
                        "No books yet.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
            items(books, key = { it.id }) { book ->
                val fraction = remember(book.id) { store.progressOf(book.id).first }
                Card(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onRead(book) },
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(book.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    book.author,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!book.bundled) {
                                TextButton(onClick = { onRemove(book) }) { Text("Remove") }
                            }
                        }
                        if (fraction > 0.005f) {
                            Text(
                                "Continue — ${((fraction) * 100).toInt()}% in",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun ReaderScreen(store: BookStore, book: Book, onBack: () -> Unit) {
    var content by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(book.id) {
        content = withContext(Dispatchers.IO) { store.content(book) }
    }

    val start = remember(book.id) { store.progressOf(book.id) }
    var fontSize by remember(book.id) { mutableStateOf(start.second) }
    val scroll = rememberScrollState()
    var restored by remember(book.id) { mutableStateOf(false) }

    // Jump back to the saved position once the text has been laid out.
    LaunchedEffect(content, scroll.maxValue) {
        if (content != null && !restored && scroll.maxValue > 0) {
            scroll.scrollTo((scroll.maxValue * start.first).toInt())
            restored = true
        }
    }
    // Save the position every couple of seconds while reading.
    LaunchedEffect(content, fontSize) {
        while (true) {
            delay(2_000)
            if (scroll.maxValue > 0) {
                store.saveProgress(
                    book.id,
                    scroll.value.toFloat() / scroll.maxValue,
                    fontSize,
                )
            }
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = {
                if (scroll.maxValue > 0) {
                    store.saveProgress(
                        book.id,
                        scroll.value.toFloat() / scroll.maxValue,
                        fontSize,
                    )
                }
                onBack()
            }) { Text("Back") }
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = { fontSize = (fontSize - 1).coerceAtLeast(12) },
            ) { Text("A−") }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(
                onClick = { fontSize = (fontSize + 1).coerceAtMost(30) },
            ) { Text("A+") }
        }

        val body = content
        if (body == null) {
            Text(
                "Opening…",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        } else if (body.isBlank()) {
            Text(
                "This book's file is missing or empty.",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(scroll)
                    .padding(horizontal = 26.dp),
            ) {
                Text(book.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    book.author,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 18.dp),
                )
                Text(
                    body,
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize * 1.6f).sp,
                )
                Spacer(Modifier.height(40.dp))
            }
            if (scroll.maxValue > 0) {
                LinearProgressIndicator(
                    progress = { scroll.value.toFloat() / scroll.maxValue },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 26.dp, vertical = 10.dp)
                        .height(4.dp),
                )
            }
        }
    }
}
