package com.keeplife.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private data class TaskItem(val id: Long, val title: String, val done: Boolean = false)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { KeepLifeApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeepLifeApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("keeplife_local", 0) }
    var tasks by remember {
        mutableStateOf(run {
            val array = JSONArray(prefs.getString("tasks", "[]") ?: "[]")
            List(array.length()) { i ->
                val item = array.getJSONObject(i)
                TaskItem(item.getLong("id"), item.getString("title"), item.getBoolean("done"))
            }
        })
    }
    var tab by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    val labels = listOf("Beranda", "Tugas", "Kalender", "Catatan", "Kebiasaan")
    val icons = listOf(Icons.Default.Home, Icons.Default.CheckCircle, Icons.Default.CalendarMonth, Icons.Default.Note, Icons.Default.Loop)

    fun save(list: List<TaskItem>) {
        tasks = list
        val json = JSONArray()
        list.forEach { json.put(JSONObject().put("id",it.id).put("title",it.title).put("done",it.done)) }
        prefs.edit().putString("tasks", json.toString()).apply()
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF426B5A), background = androidx.compose.ui.graphics.Color(0xFFF7F8F6))) {
        Scaffold(
            topBar = { TopAppBar(title = { Column {
                Text("KeepLife", fontWeight = FontWeight.Bold)
                Text(labels[tab], style = MaterialTheme.typography.labelMedium)
            } }) },
            bottomBar = { NavigationBar { labels.forEachIndexed { i, label ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icons[i], label) }, label = { Text(label) })
            } } },
            floatingActionButton = { if (tab < 2) FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, "Tambah") } }
        ) { padding ->
            when (tab) {
                0 -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
                    Text("Ringkasan hari ini", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("${tasks.count { it.done }} dari ${tasks.size} tugas selesai", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(18.dp))
                    Card(shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Tugas", fontWeight = FontWeight.SemiBold)
                            if (tasks.isEmpty()) Text("Belum ada tugas. Tekan + untuk menambahkan.", Modifier.padding(top=12.dp))
                            tasks.take(5).forEach { t ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(t.done, { done -> save(tasks.map { if (it.id==t.id) it.copy(done=done) else it }) })
                                    Text(t.title)
                                }
                            }
                        }
                    }
                }
                1 -> if (tasks.isEmpty()) Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text("Belum ada tugas. Tekan + untuk membuat.")
                } else LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=14.dp)) {
                    items(tasks, key={it.id}) { t ->
                        Card(Modifier.fillMaxWidth().padding(vertical=5.dp), shape=RoundedCornerShape(16.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(t.done, { done -> save(tasks.map { if(it.id==t.id) it.copy(done=done) else it }) })
                                Text(t.title, Modifier.weight(1f))
                                IconButton(onClick={save(tasks.filterNot { it.id==t.id })}) { Icon(Icons.Default.DeleteOutline,"Hapus") }
                            }
                        }
                    }
                }
                else -> Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment=Alignment.Center) {
                    Text("${labels[tab]} belum tersedia pada versi awal.", color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (showAdd) AlertDialog(
        onDismissRequest={showAdd=false; title=""},
        title={Text("Tugas baru")},
        text={OutlinedTextField(title,{title=it},label={Text("Nama tugas")},singleLine=true)},
        confirmButton={TextButton(onClick={
            if(title.isNotBlank()) save(tasks + TaskItem(System.currentTimeMillis(),title.trim()))
            title=""; showAdd=false
        }) { Text("Simpan") }},
        dismissButton={TextButton(onClick={showAdd=false;title=""}) { Text("Batal") }}
    )
}