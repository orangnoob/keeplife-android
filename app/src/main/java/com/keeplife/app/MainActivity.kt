package com.keeplife.app

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.media.MediaRecorder
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.AudioAttributes
import android.graphics.BitmapFactory
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.net.HttpURLConnection
import java.net.URL
import android.provider.Settings
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private data class Entry(
    val id: Long = 0, val kind: String, val title: String, val body: String = "",
    val due: String = "", val priority: Int = 1, val done: Boolean = false,
    val repeat: String = "Tidak", val reminder: Boolean = false, val reminderTime: String = "09:00"
)

private fun isValidDate(value:String):Boolean = try {
    val f=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { isLenient=false }
    f.parse(value)?.let { f.format(it)==value }==true
} catch(_:Exception){false}

private data class HabitLog(val habitId: Long, val date: String)

private class KeepDb(context: Context) : SQLiteOpenHelper(context, "keeplife.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE entries(id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL DEFAULT '', due TEXT NOT NULL DEFAULT '', priority INTEGER NOT NULL DEFAULT 1, done INTEGER NOT NULL DEFAULT 0, repeat TEXT NOT NULL DEFAULT 'Tidak', reminder INTEGER NOT NULL DEFAULT 0, reminder_time TEXT NOT NULL DEFAULT '09:00')")
        db.execSQL("CREATE TABLE habit_logs(habit_id INTEGER NOT NULL, log_date TEXT NOT NULL, PRIMARY KEY(habit_id,log_date))")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if(oldVersion < 2) db.execSQL("ALTER TABLE entries ADD COLUMN reminder_time TEXT NOT NULL DEFAULT '09:00'")
        if(oldVersion < 3) {
            db.execSQL("CREATE TABLE habit_logs(habit_id INTEGER NOT NULL, log_date TEXT NOT NULL, PRIMARY KEY(habit_id,log_date))")
            db.execSQL("INSERT OR IGNORE INTO habit_logs(habit_id,log_date) SELECT id,CASE WHEN due='' THEN date('now','localtime') ELSE due END FROM entries WHERE kind='habit' AND done=1")
        }
    }
    fun all(): List<Entry> {
        val result = mutableListOf<Entry>()
        readableDatabase.rawQuery("SELECT id,kind,title,body,due,priority,done,repeat,reminder,reminder_time FROM entries ORDER BY due,title", null).use { c ->
            while (c.moveToNext()) result += Entry(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getInt(5),c.getInt(6)==1,c.getString(7),c.getInt(8)==1,c.getString(9))
        }
        return result
    }
    fun save(e: Entry): Long {
        val values = android.content.ContentValues().apply {
            put("kind",e.kind); put("title",e.title); put("body",e.body); put("due",e.due)
            put("priority",e.priority); put("done",if(e.done) 1 else 0); put("repeat",e.repeat); put("reminder",if(e.reminder) 1 else 0); put("reminder_time",e.reminderTime)
        }
        return if(e.id == 0L) writableDatabase.insert("entries",null,values) else {
            writableDatabase.update("entries",values,"id=?", arrayOf(e.id.toString())); e.id
        }
    }
    fun delete(id: Long) {
        writableDatabase.delete("habit_logs","habit_id=?",arrayOf(id.toString()))
        writableDatabase.delete("entries","id=?",arrayOf(id.toString()))
    }
    fun habitDates(habitId: Long): List<String> {
        val dates=mutableListOf<String>()
        readableDatabase.rawQuery("SELECT log_date FROM habit_logs WHERE habit_id=? ORDER BY log_date",arrayOf(habitId.toString())).use { c -> while(c.moveToNext()) dates += c.getString(0) }
        return dates
    }
    fun setHabitDone(habitId: Long, date: String, done: Boolean) {
        if(done) writableDatabase.execSQL("INSERT OR IGNORE INTO habit_logs(habit_id,log_date) VALUES(?,?)",arrayOf(habitId,date))
        else writableDatabase.delete("habit_logs","habit_id=? AND log_date=?",arrayOf(habitId.toString(),date))
        val latest=habitDates(habitId).lastOrNull().orEmpty()
        val entry=all().firstOrNull { it.id==habitId } ?: return
        save(entry.copy(done=latest==today(),due=latest))
    }
    fun exportJson(): String {
        val array = JSONArray()
        all().forEach { e -> array.put(JSONObject().put("id",e.id).put("kind",e.kind).put("title",e.title).put("body",e.body).put("due",e.due).put("priority",e.priority).put("done",e.done).put("repeat",e.repeat).put("reminder",e.reminder).put("reminderTime",e.reminderTime)) }
        val logs=JSONArray()
        all().filter { it.kind=="habit" }.forEach { habit -> habitDates(habit.id).forEach { date -> logs.put(JSONObject().put("habitId",habit.id).put("date",date)) } }
        return JSONObject().put("format","keeplife-backup-v1").put("entries",array).put("habitLogs",logs).toString(2)
    }
    fun importJson(raw: String) {
        val root=JSONObject(raw)
        val arr=root.getJSONArray("entries")
        if(arr.length()>10000) throw IllegalArgumentException("Jumlah data backup terlalu banyak")
        val allowedKinds=setOf("task","note","habit","goal","important","inbox","journal","voice","photo")
        val allowedRepeats=setOf("Tidak","Harian","Mingguan","Bulanan")
        for(i in 0 until arr.length()) {
            val o=arr.getJSONObject(i)
            val kind=o.optString("kind")
            val title=o.optString("title").trim()
            val due=o.optString("due")
            val repeat=o.optString("repeat","Tidak")
            val time=o.optString("reminderTime","09:00")
            val parts=time.split(":")
            val timeValid=parts.size==2 && (parts[0].toIntOrNull() ?: -1) in 0..23 && (parts[1].toIntOrNull() ?: -1) in 0..59
            if(kind !in allowedKinds || title.isBlank()) throw IllegalArgumentException("Data backup memiliki jenis atau judul yang tidak valid")
            if(due.isNotBlank() && !isValidDate(due)) throw IllegalArgumentException("Tanggal pada backup tidak valid")
            if(repeat !in allowedRepeats || !timeValid) throw IllegalArgumentException("Pengaturan pengulangan atau jam backup tidak valid")
            if(o.optBoolean("reminder") && (due.isBlank() || !timeValid)) throw IllegalArgumentException("Pengingat pada backup tidak valid")
        }
        val logs=root.optJSONArray("habitLogs") ?: JSONArray()
        if(logs.length()>100000) throw IllegalArgumentException("Riwayat habit backup terlalu banyak")
        for(i in 0 until logs.length()) {
            val log=logs.getJSONObject(i)
            if(!isValidDate(log.optString("date"))) throw IllegalArgumentException("Tanggal riwayat habit tidak valid")
        }
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("habit_logs",null,null)
            writableDatabase.delete("entries",null,null)
            val idMap=HashMap<Long,Long>()
            for(i in 0 until arr.length()) {
                val o=arr.getJSONObject(i)
                val oldId=o.optLong("id",0L)
                val newId=save(Entry(kind=o.getString("kind"),title=o.getString("title").trim(),body=o.optString("body"),due=o.optString("due"),priority=o.optInt("priority",1),done=o.optBoolean("done"),repeat=o.optString("repeat","Tidak"),reminder=o.optBoolean("reminder"),reminderTime=o.optString("reminderTime","09:00")))
                if(oldId>0L) idMap[oldId]=newId
            }
            for(i in 0 until logs.length()) {
                val log=logs.getJSONObject(i)
                val mapped=idMap[log.optLong("habitId",0L)] ?: continue
                val date=log.optString("date")
                writableDatabase.execSQL("INSERT OR IGNORE INTO habit_logs(habit_id,log_date) VALUES(?,?)",arrayOf(mapped,date))
            }
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }
}


private fun createMediaBackup(context: Context, db: KeepDb, output: java.io.OutputStream) {
    ZipOutputStream(output).use { zip ->
        val backup = JSONObject(db.exportJson())
        val entries = backup.getJSONArray("entries")
        for (index in 0 until entries.length()) {
            val item = entries.getJSONObject(index)
            val kind = item.optString("kind")
            if (kind == "voice" || kind == "photo") {
                val file = File(item.optString("body"))
                if (!file.isFile || file.length() <= 0L) throw IllegalStateException("File media tidak ditemukan atau kosong: ${item.optString("title")}")
                val safeName = file.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val archivePath = "media/${index}_${safeName}"
                zip.putNextEntry(ZipEntry(archivePath))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                item.put("mediaEntry", archivePath)
            }
        }
        val metadata=JSONObject()
            .put("format","keeplife-backup-v1")
            .put("createdAt",SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX",Locale.US).format(Date()))
            .put("entryCount",entries.length())
        zip.putNextEntry(ZipEntry("metadata.json"))
        zip.write(metadata.toString().toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        zip.putNextEntry(ZipEntry("database.json"))
        zip.write(backup.toString(2).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }
}

private fun restoreMediaBackup(context: Context, db: KeepDb, input: java.io.InputStream) {
    val archived = HashMap<String, ByteArray>()
    var totalBytes = 0L
    var entryCount = 0
    ZipInputStream(input).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (!entry.isDirectory) {
                entryCount++
                if(entryCount>5002) throw IllegalArgumentException("Backup berisi terlalu banyak file")
                val name=entry.name
                if(name!="database.json" && name!="metadata.json" && !(name.startsWith("media/") && !name.contains("..") && !name.contains('\\'))) {
                    throw IllegalArgumentException("Isi backup tidak dikenal")
                }
                if(archived.containsKey(name)) throw IllegalArgumentException("Backup memiliki nama file duplikat")
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val count = zip.read(chunk)
                    if (count < 0) break
                    totalBytes += count
                    if (totalBytes > 100L * 1024L * 1024L) throw IllegalArgumentException("Ukuran backup melebihi 100 MB")
                    buffer.write(chunk, 0, count)
                }
                archived[name] = buffer.toByteArray()
            }
            zip.closeEntry()
        }
    }
    val databaseBytes = archived["database.json"] ?: throw IllegalArgumentException("database.json tidak ditemukan")
    val backup = JSONObject(databaseBytes.toString(Charsets.UTF_8))
    if (backup.optString("format") != "keeplife-backup-v1") throw IllegalArgumentException("Versi format backup tidak didukung")
    archived["metadata.json"]?.let {
        val metadata=JSONObject(it.toString(Charsets.UTF_8))
        if(metadata.optString("format")!="keeplife-backup-v1" || metadata.optInt("entryCount",-1)!=backup.getJSONArray("entries").length()) {
            throw IllegalArgumentException("Metadata backup tidak sesuai")
        }
    }
    val entries = backup.getJSONArray("entries")
    val mediaReferences=HashSet<String>()
    for(index in 0 until entries.length()) {
        val item=entries.getJSONObject(index)
        val kind=item.optString("kind")
        val mediaEntry=item.optString("mediaEntry")
        if(kind=="voice" || kind=="photo") {
            if(mediaEntry.isBlank() || !mediaEntry.startsWith("media/") || !mediaReferences.add(mediaEntry) || !archived.containsKey(mediaEntry)) {
                throw IllegalArgumentException("Referensi media tidak lengkap atau duplikat")
            }
        } else if(mediaEntry.isNotBlank()) throw IllegalArgumentException("Referensi media tidak sesuai jenis data")
    }
    val mediaDir=File(context.filesDir,"media").apply { if(!exists() && !mkdirs()) throw IllegalStateException("Tidak dapat membuat folder media") }
    val createdFiles=mutableListOf<File>()
    try {
        for(index in 0 until entries.length()) {
            val item=entries.getJSONObject(index)
            val mediaEntry=item.optString("mediaEntry")
            if(mediaEntry.isNotBlank()) {
                val originalName=mediaEntry.substringAfterLast('/').substringAfter('_')
                    .replace(Regex("[^A-Za-z0-9._-]"),"_").ifBlank { "memo.bin" }
                val destination=File(mediaDir,"restore_${System.currentTimeMillis()}_${index}_${originalName}")
                destination.outputStream().use { it.write(archived.getValue(mediaEntry)) }
                if(!destination.isFile || destination.length()==0L) throw IllegalStateException("Gagal menulis file media")
                createdFiles.add(destination)
                item.put("body",destination.absolutePath)
            }
            item.remove("mediaEntry")
        }
        db.importJson(backup.toString())
    } catch(e:Exception) {
        createdFiles.forEach { it.delete() }
        throw e
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createChannel()
        setContent { KeepLifeRoot(KeepDb(this)) }
    }
    override fun onResume() {
        super.onResume()
        KeepDb(this).all().filter { it.reminder && !it.done }.forEach { scheduleReminder(this,it) }
    }
    private fun createChannel() { createReminderNotificationChannel(this) }
}

private fun reminderChannelId(context: Context): String {
    val sound=context.getSharedPreferences("keeplife_settings",Context.MODE_PRIVATE).getString("notification_sound","") ?: ""
    return "keeplife_reminders_${sound.hashCode()}"
}
private fun createReminderNotificationChannel(context: Context) {
    if(Build.VERSION.SDK_INT>=26) {
        val manager=context.getSystemService(NotificationManager::class.java)
        val sound=context.getSharedPreferences("keeplife_settings",Context.MODE_PRIVATE).getString("notification_sound","") ?: ""
        val channel=NotificationChannel(reminderChannelId(context),"Pengingat KeepLife",NotificationManager.IMPORTANCE_DEFAULT)
        val audioAttributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        if(sound=="silent") channel.setSound(null,audioAttributes)
        else if(sound.isNotBlank()) channel.setSound(Uri.parse(sound),audioAttributes)
        manager.createNotificationChannel(channel)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if(intent.action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            KeepDb(context).all().filter { it.reminder && !it.done }.forEach { scheduleReminder(context,it) }
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id=intent.getIntExtra("id",0).toLong()
        val entry=KeepDb(context).all().firstOrNull { it.id==id } ?: return
        if(!entry.reminder) return
        if(entry.done) {
            if(entry.kind=="habit" && entry.repeat!="Tidak") {
                val baseDate=if(entry.due.isBlank() || entry.due<today()) today() else entry.due
                val next=entry.copy(done=false,due=nextDate(baseDate,entry.repeat))
                KeepDb(context).save(next)
                scheduleReminder(context,next)
            }
            return
        }
        val snoozeIntent=PendingIntent.getBroadcast(context,id.toInt(),Intent(context,SnoozeReceiver::class.java).putExtra("id",id.toInt()),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val dismissIntent=PendingIntent.getBroadcast(context,id.toInt()+100000,Intent(context,DismissReminderReceiver::class.java).putExtra("id",id.toInt()),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification=NotificationCompat.Builder(context,reminderChannelId(context))
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("KeepLife")
            .setContentText(entry.title).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .addAction(android.R.drawable.ic_lock_idle_alarm,"Tunda 10 menit",snoozeIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel,"Selesai",dismissIntent).build()
        if(Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
            ContextCompat.getSystemService(context,NotificationManager::class.java)?.notify(id.toInt(),notification)
        if(entry.repeat!="Tidak") {
            val next=entry.copy(due=nextDate(entry.due,entry.repeat))
            KeepDb(context).save(next)
            scheduleReminder(context,next)
        }
    }
}


class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id=intent.getIntExtra("id",0)
        if(id==0) return
        val alarmIntent=Intent(context,ReminderReceiver::class.java).putExtra("id",id)
        // Keep snooze separate from the regular recurring alarm PendingIntent.
        val pending=PendingIntent.getBroadcast(context,id+2000000,alarmIntent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val trigger=System.currentTimeMillis()+10*60*1000L
        val alarm=context.getSystemService(AlarmManager::class.java)
        if(Build.VERSION.SDK_INT>=31 && alarm.canScheduleExactAlarms()) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,pending)
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,pending)
    }
}
class DismissReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id=intent.getIntExtra("id",0)
        ContextCompat.getSystemService(context,NotificationManager::class.java)?.cancel(id)
    }
}

private val tabs = listOf("Home","Library","Settings")
private val kinds = listOf("task","note","habit","goal","important","inbox")
private fun today(): String = SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date())
private fun cancelReminder(context: Context, entry: Entry) {
    if(entry.id==0L) return
    val intent=Intent(context,ReminderReceiver::class.java)
    val alarm=context.getSystemService(AlarmManager::class.java)
    val pending=PendingIntent.getBroadcast(context,entry.id.toInt(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    alarm.cancel(pending)
    val snoozeIntent=Intent(context,ReminderReceiver::class.java).putExtra("id",entry.id.toInt())
    val snooze=PendingIntent.getBroadcast(context,entry.id.toInt()+2000000,snoozeIntent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    alarm.cancel(snooze)
}
private fun scheduleReminder(context: Context, entry: Entry) {
    if(entry.id==0L) return
    // Replace any previously scheduled alarm, including when the new reminder
    // is disabled, invalid, or already in the past.
    cancelReminder(context,entry)
    if(!entry.reminder || entry.due.isBlank()) return
    try {
        val dateParts=entry.due.split("-")
        val timeParts=entry.reminderTime.split(":")
        if(dateParts.size!=3 || timeParts.size!=2) return
        val year=dateParts[0].toIntOrNull() ?: return
        val month=dateParts[1].toIntOrNull() ?: return
        val day=dateParts[2].toIntOrNull() ?: return
        val hour=timeParts[0].toIntOrNull() ?: return
        val minute=timeParts[1].toIntOrNull() ?: return
        if(!isValidDate(entry.due) || month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59) return
        val cal=Calendar.getInstance().apply {
            clear()
            set(year,month-1,day,hour,minute,0)
        }
        if(cal.timeInMillis <= System.currentTimeMillis()) return
        val intent=Intent(context,ReminderReceiver::class.java).putExtra("title",entry.title).putExtra("id",entry.id.toInt())
        val pending=PendingIntent.getBroadcast(context,entry.id.toInt(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val alarm=context.getSystemService(AlarmManager::class.java)
        if(Build.VERSION.SDK_INT >= 31 && alarm.canScheduleExactAlarms()) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,cal.timeInMillis,pending)
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,cal.timeInMillis,pending)
    } catch (_: Exception) {
        cancelReminder(context,entry)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeepLifeRoot(db: KeepDb) {
    val context= androidx.compose.ui.platform.LocalContext.current
    var entries by remember { mutableStateOf(db.all()) }
    var tab by remember { mutableIntStateOf(0) }
    var librarySection by remember { mutableStateOf("Tasks") }
    var dark by remember { mutableStateOf(context.getSharedPreferences("keeplife_settings",Context.MODE_PRIVATE).getBoolean("dark_theme",false)) }
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var addingKind by remember { mutableStateOf("task") }
    var showEditor by remember { mutableStateOf(false) }
    var calendarMode by remember { mutableStateOf("Bulan") }
    var calendarDate by remember { mutableStateOf(today()) }
    var info by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Entry?>(null) }
    val refresh={ entries=db.all() }
    val requestNotification=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val soundPicker=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if(result.resultCode==Activity.RESULT_OK) {
            val picked=result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            context.getSharedPreferences("keeplife_settings",Context.MODE_PRIVATE).edit().putString("notification_sound",picked?.toString() ?: "silent").apply()
            createReminderNotificationChannel(context)
            info="Suara notifikasi berhasil diperbarui"
        }
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if(uri!=null) try {
            val stream=context.contentResolver.openOutputStream(uri) ?: throw IllegalStateException("File tujuan tidak dapat dibuka")
            stream.use { createMediaBackup(context,db,it) }
            var sizeBytes=0L
            context.contentResolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use { cursor ->
                val column=cursor.getColumnIndex(OpenableColumns.SIZE)
                if(column>=0 && cursor.moveToFirst() && !cursor.isNull(column)) sizeBytes=cursor.getLong(column)
            }
            val sizeLabel=if(sizeBytes>0L) String.format(Locale.US,"%.2f MB",sizeBytes/1024.0/1024.0) else "ukuran tidak tersedia"
            val dateLabel=SimpleDateFormat("dd MMM yyyy, HH:mm",Locale("id","ID")).format(Date())
            info="Backup berhasil disimpan · $sizeLabel · $dateLabel"
        } catch(e:Exception){info="Gagal backup: ${e.message}"}
    }
    val import=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) try { val bytes=context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalArgumentException("File tidak dapat dibuka"); val first=bytes.firstOrNull { !it.toInt().toChar().isWhitespace() }?.toInt()?.toChar(); if(first=='{') db.importJson(bytes.toString(Charsets.UTF_8)) else restoreMediaBackup(context,db,bytes.inputStream()); db.all().filter { it.reminder && !it.done }.forEach { scheduleReminder(context,it) }; refresh(); info="Restore data dan media berhasil" } catch(e:Exception){info="File backup tidak valid: \${e.message}"}
    }
    val colors=if(dark) darkColorScheme(primary= androidx.compose.ui.graphics.Color(0xFFA7C9B6),surface= androidx.compose.ui.graphics.Color(0xFF171A18),background= androidx.compose.ui.graphics.Color(0xFF101311)) else lightColorScheme(primary= androidx.compose.ui.graphics.Color(0xFF416B56),surface= androidx.compose.ui.graphics.Color.White,background= androidx.compose.ui.graphics.Color(0xFFF7F8F6))
    MaterialTheme(colorScheme=colors) {
        Scaffold(
            topBar={ TopAppBar(title={Column { Text("KeepLife",fontWeight=FontWeight.Bold); Text(tabs[tab],style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }}) },
            bottomBar={ NavigationBar {
                tabs.forEachIndexed { i,label ->
                    val icon=when(i){0->Icons.Outlined.Home;1->Icons.Outlined.Folder;else->Icons.Outlined.Settings}
                    NavigationBarItem(selected=tab==i,onClick={tab=i},icon={Icon(icon,label)},label={Text(label)})
                }
            } },
            floatingActionButton={
                if(tab!=2) FloatingActionButton(onClick={
                    addingKind=if(tab==0) "task" else when(librarySection) {
                        "Tasks"->"task";"Notes"->"note";"Habits"->"habit";"Journal"->"journal"
                        "Goals"->"goal";"Important Dates"->"important";"Brain Dump"->"inbox";else->"task"
                    }
                    editing=null;showEditor=true
                }) { Icon(Icons.Outlined.Add,"Tambah") }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if(tab!=2) OutlinedTextField(search,{search=it},Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),placeholder={Text("Cari semua data...")},leadingIcon={Icon(Icons.Outlined.Search,null)},singleLine=true)
                val filtered=entries.filter { search.isBlank() || (it.title+" "+it.body).contains(search,true) }
                when(tab) {
                    0 -> {
                        HomeScreen(entries,onOpen={tab=1;librarySection="Tasks"},onEdit={editing=it;addingKind=it.kind;showEditor=true},onDelete={pendingDelete=it})
                    }
                    1 -> {
                        val sections=listOf("Tasks","Calendar","Notes","Habits","Journal","Goals","Important Dates","Brain Dump")
                        val sectionMeta=sections.map { section ->
                            val count=when(section) {
                                "Tasks"->entries.count { it.kind=="task" }
                                "Calendar"->entries.count { it.kind in listOf("task","goal","important") }
                                "Notes"->entries.count { it.kind=="note" }
                                "Habits"->entries.count { it.kind=="habit" }
                                "Journal"->entries.count { it.kind in listOf("journal","voice","photo") }
                                "Goals"->entries.count { it.kind=="goal" }
                                "Important Dates"->entries.count { it.kind=="important" }
                                else->entries.count { it.kind=="inbox" }
                            }
                            val icon=when(section) {
                                "Tasks"->Icons.Outlined.CheckCircle
                                "Calendar"->Icons.Outlined.CalendarMonth
                                "Notes"->Icons.Outlined.StickyNote2
                                "Habits"->Icons.Outlined.Repeat
                                "Journal"->Icons.Outlined.Book
                                "Goals"->Icons.Outlined.Flag
                                "Important Dates"->Icons.Outlined.Event
                                else->Icons.Outlined.Inbox
                            }
                            Triple(section,count,icon)
                        }
                        Column(Modifier.fillMaxSize()) {
                            Column(Modifier.fillMaxWidth().padding(start=16.dp,end=16.dp,top=8.dp,bottom=4.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                Text("Library",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                                Text("Pilih kategori untuk mengelola data pribadi.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp,vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                sectionMeta.forEach { (section,count,icon) ->
                                    val selected=librarySection==section
                                    Card(
                                        modifier=Modifier.width(112.dp).height(78.dp).clickable { librarySection=section },
                                        shape=RoundedCornerShape(16.dp),
                                        colors=CardDefaults.cardColors(containerColor=if(selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        Column(Modifier.fillMaxSize().padding(horizontal=12.dp,vertical=9.dp),verticalArrangement=Arrangement.SpaceBetween) {
                                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                                                Icon(icon,null,tint=if(selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary)
                                                Text(count.toString(),style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,color=if(selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text(section,style=MaterialTheme.typography.labelLarge,fontWeight=if(selected) FontWeight.Bold else FontWeight.Medium,maxLines=1,color=if(selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(librarySection,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                                Text(sectionMeta.first { it.first==librarySection }.second.toString()+" item",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            when(librarySection) {
                                "Calendar" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                    CalendarMonthView(
                                        entries=filtered.filter { it.kind in listOf("task","goal","important") },
                                        selectedDate=calendarDate,
                                        onDateSelected={calendarDate=it},
                                        onEdit={editing=it;addingKind=it.kind;showEditor=true},
                                        onToggle={e,done->
                                            db.save(e.copy(done=done))
                                            if(done) cancelReminder(context,e) else if(e.reminder) scheduleReminder(context,e)
                                            if(e.kind=="task" && done && e.repeat!="Tidak") {
                                                val next=e.copy(id=0,done=false,due=nextDate(e.due,e.repeat))
                                                val nextId=db.save(next)
                                                if(next.reminder) scheduleReminder(context,next.copy(id=nextId))
                                            }
                                            refresh()
                                        },
                                        onDelete={e->pendingDelete=e}
                                    )
                                    GlobalCalendarEvents()
                                }
                                "Journal" -> JournalScreen(entries.filter { it.kind=="journal" || it.kind=="voice" || it.kind=="photo" },onEdit={editing=it;addingKind=it.kind;showEditor=true},onDelete={pendingDelete=it},onSaveMedia={kind,title,path->db.save(Entry(kind=kind,title=title,body=path,due=today()));refresh()})
                                else -> {
                                    val kind=when(librarySection) {"Tasks"->"task";"Notes"->"note";"Habits"->"habit";"Goals"->"goal";"Important Dates"->"important";else->"inbox"}
                                    val selected=filtered.filter { it.kind==kind }
                                    if(kind=="habit") {
                                        HabitScreen(selected,db,{editing=it;addingKind=it.kind;showEditor=true},{e->cancelReminder(context,e);db.delete(e.id);refresh()},{refresh()})
                                    } else EntryList(selected,{editing=it;addingKind=it.kind;showEditor=true},{e,done->
                                        db.save(e.copy(done=done,due=e.due))
                                        if(done) cancelReminder(context,e) else if(e.reminder) scheduleReminder(context,e)
                                        if(e.kind=="task" && done && e.repeat!="Tidak") { val next=e.copy(id=0,done=false,due=nextDate(e.due,e.repeat));val nextId=db.save(next);if(next.reminder) scheduleReminder(context,next.copy(id=nextId)) }
                                        refresh()
                                    },{e->cancelReminder(context,e);db.delete(e.id);refresh()})
                                }
                            }
                        }
                    }
                    else -> Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=14.dp),
                        verticalArrangement=Arrangement.spacedBy(14.dp)
                    ) {
                        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text("Pengaturan",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                            Text("Atur tampilan, data, dan pengingat aplikasi.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Text("Tampilan",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                                ListItem(
                                    headlineContent={Text("Tema gelap")},
                                    supportingContent={Text("Simpan pilihan tema untuk penggunaan berikutnya.")},
                                    trailingContent={Switch(checked=dark,onCheckedChange={enabled->dark=enabled;context.getSharedPreferences("keeplife_settings",Context.MODE_PRIVATE).edit().putBoolean("dark_theme",enabled).apply()})}
                                )
                            }
                        }
                        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                                Text("Data & cadangan",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                                Text("Simpan database beserta foto dan rekaman suara dalam satu file ZIP.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(onClick={export.launch("KeepLife-backup.zip")},modifier=Modifier.fillMaxWidth()) {
                                    Icon(Icons.Outlined.FileDownload,null);Spacer(Modifier.width(8.dp));Text("Buat backup")
                                }
                                OutlinedButton(onClick={import.launch(arrayOf("application/zip","application/json","text/*"))},modifier=Modifier.fillMaxWidth()) {
                                    Icon(Icons.Outlined.FileUpload,null);Spacer(Modifier.width(8.dp));Text("Restore backup")
                                }
                            }
                        }
                        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                                Text("Notifikasi & alarm",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                                Text("Pilih suara yang digunakan untuk pengingat KeepLife.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedButton(onClick={
                                    val current=context.getSharedPreferences("keeplife_settings",Context.MODE_PRIVATE).getString("notification_sound","")
                                    val intent=Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_NOTIFICATION).putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE,"Pilih suara pengingat").putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,true).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT,true)
                                    if(!current.isNullOrBlank() && current!="silent") intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,Uri.parse(current))
                                    soundPicker.launch(intent)
                                },modifier=Modifier.fillMaxWidth()) {
                                    Icon(Icons.Outlined.NotificationsActive,null);Spacer(Modifier.width(8.dp));Text("Pilih suara notifikasi")
                                }
                                Text("Izin notifikasi dan alarm dapat diatur melalui pengaturan perangkat.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Text("KeepLife",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                                Text("Versi ${BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.bodyMedium)
                                Text("Produktivitas pribadi dengan penyimpanan lokal.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        if(showEditor) EntryEditor(editing,addingKind,{showEditor=false;editing=null},{e->
            val duplicate=entries.any { it.id!=e.id && it.kind==e.kind && it.title.trim().equals(e.title.trim(),true) && it.due==e.due }
            if(duplicate) {
                info="Data serupa sudah ada. Gunakan judul atau tanggal yang berbeda."
            } else try {
                val id=db.save(e);val saved=e.copy(id=id)
                if(saved.reminder) {
                    if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) requestNotification.launch(Manifest.permission.POST_NOTIFICATIONS)
                    if(Build.VERSION.SDK_INT>=31 && !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:${context.packageName}")))
                    scheduleReminder(context,saved)
                } else cancelReminder(context,saved)
                refresh();showEditor=false;editing=null
            } catch(e:Exception) {
                info="Gagal menyimpan data: ${e.message ?: "Kesalahan database"}"
            }
        })
        pendingDelete?.let { target ->
            AlertDialog(
                onDismissRequest={pendingDelete=null},
                title={Text("Hapus data?")},
                text={Text("Data \"${target.title}\" akan dihapus. Tindakan ini tidak dapat dibatalkan.")},
                confirmButton={TextButton(onClick={
                    try {
                        cancelReminder(context,target)
                        if(target.kind=="voice" || target.kind=="photo") File(target.body).delete()
                        db.delete(target.id)
                        refresh()
                    } catch(e:Exception) { info="Gagal menghapus data: ${e.message}" }
                    pendingDelete=null
                }) { Text("Hapus",color=MaterialTheme.colorScheme.error) }},
                dismissButton={TextButton(onClick={pendingDelete=null}) { Text("Batal") }}
            )
        }
        if(info.isNotBlank()) AlertDialog(onDismissRequest={info=""},confirmButton={TextButton(onClick={info=""}){Text("OK")}},text={Text(info)})
    }
}

@Composable
private fun HomeScreen(entries: List<Entry>, onOpen:(Int)->Unit, onEdit:(Entry)->Unit, onDelete:(Entry)->Unit) {
    val tasks=entries.filter { it.kind=="task" }
    val completed=tasks.count { it.done }
    val todayTasks=tasks.filter { !it.done && (it.due.isBlank() || it.due<=today()) }.take(4)
    val progress=if(tasks.isEmpty()) 0f else completed.toFloat()/tasks.size
    val dateLabel=SimpleDateFormat("EEEE, d MMMM yyyy",Locale("id","ID")).format(Date())

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=18.dp, vertical=16.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text("Dashboard",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.SemiBold)
            Text("Selamat datang kembali",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
            Text(dateLabel,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Card(
            modifier=Modifier.fillMaxWidth(),
            shape=RoundedCornerShape(24.dp),
            colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text("Produktivitas",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("$completed dari ${tasks.size} tugas selesai",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text("${(progress*100).toInt()}%",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.onPrimaryContainer)
                }
                LinearProgressIndicator(progress=progress,modifier=Modifier.fillMaxWidth().height(8.dp),color=MaterialTheme.colorScheme.primary,trackColor=MaterialTheme.colorScheme.surface.copy(alpha=0.55f))
            }
        }

        Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("Ringkasan",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            val summaries=listOf(
                Triple("Tugas",tasks.size,Icons.Outlined.CheckCircle),
                Triple("Catatan",entries.count{it.kind=="note"},Icons.Outlined.EditNote),
                Triple("Kebiasaan",entries.count{it.kind=="habit"},Icons.Outlined.Repeat),
                Triple("Target",entries.count{it.kind=="goal"},Icons.Outlined.Flag)
            )
            summaries.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    row.forEach { (label,count,icon) ->
                        Card(Modifier.weight(1f),shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Icon(icon,null,tint=MaterialTheme.colorScheme.primary)
                                Text(count.toString(),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                                Text(label,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("Fokus hari ini",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                TextButton(onClick={onOpen(1)}) { Text("Lihat semua") }
            }
            if(todayTasks.isEmpty()) {
                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp)) {
                    Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.TaskAlt,null,tint=MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Tidak ada tugas mendesak",fontWeight=FontWeight.SemiBold)
                            Text("Semua tugas yang jatuh tempo hari ini sudah ditangani.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else todayTasks.forEach { entry ->
                Card(onClick={onEdit(entry)},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)) {
                    Row(Modifier.padding(horizontal=14.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Outlined.RadioButtonUnchecked,null,tint=MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(entry.title,fontWeight=FontWeight.Medium)
                            Text(if(entry.due.isBlank()) "Tanpa tenggat" else entry.due,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick={onDelete(entry)}) { Icon(Icons.Outlined.DeleteOutline,"Hapus tugas") }
                    }
                }
            }
        }

        OutlinedButton(onClick={onOpen(1)},modifier=Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.FolderOpen,null)
            Spacer(Modifier.width(8.dp))
            Text("Buka Library")
        }
    }
}

@Composable
private fun EmptyState(title:String, message:String) {
    Box(Modifier.fillMaxWidth().padding(20.dp),contentAlignment=Alignment.Center) {
        Card(shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Inbox,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(30.dp))
                Text(title,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
                Text(message,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LoadingState(message:String) {
    Card(
        modifier=Modifier.fillMaxWidth().padding(vertical=8.dp),
        shape=RoundedCornerShape(16.dp),
        colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(Modifier.size(22.dp),strokeWidth=2.dp)
            Text(message,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ErrorState(message:String,onRetry:()->Unit) {
    Card(
        modifier=Modifier.fillMaxWidth().padding(vertical=8.dp),
        shape=RoundedCornerShape(16.dp),
        colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.ErrorOutline,null,tint=MaterialTheme.colorScheme.onErrorContainer)
                Text("Terjadi kesalahan",fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.onErrorContainer)
            }
            Text(message,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onErrorContainer)
            TextButton(onClick=onRetry) { Text("Coba lagi") }
        }
    }
}

@Composable
private fun EntryList(entries: List<Entry>, onEdit:(Entry)->Unit, onToggle:(Entry,Boolean)->Unit, onDelete:(Entry)->Unit) {
    if(entries.isEmpty()) EmptyState("Belum ada data","Tekan + untuk menambahkan item.")
    else LazyColumn(contentPadding=PaddingValues(horizontal=12.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
        items(entries,key={it.id}) { e->
            Card(shape=RoundedCornerShape(17.dp),modifier=Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start=8.dp,end=4.dp,top=7.dp,bottom=7.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(e.kind=="task" || e.kind=="habit") Checkbox(if(e.kind=="habit") e.done && e.due==today() else e.done,{onToggle(e,it)})
                    Column(Modifier.weight(1f).padding(vertical=5.dp)) {
                        Text(e.title,fontWeight=FontWeight.Medium)
                        val detail=listOf(e.due,if(e.kind=="task") "Prioritas ${e.priority}" else "",e.repeat.takeIf{it!="Tidak"} ?: "").filter{it.isNotBlank()}.joinToString(" · ")
                        if(detail.isNotBlank()) Text(detail,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(e.kind=="note" && e.body.lines().any { it.startsWith("[ ]") || it.startsWith("[x]") }) {
                            e.body.lines().forEachIndexed { index, line ->
                                if(line.startsWith("[ ]") || line.startsWith("[x]")) Row(verticalAlignment=Alignment.CenterVertically) {
                                    Checkbox(line.startsWith("[x]"),{ checked ->
                                        val lines=e.body.lines().toMutableList()
                                        lines[index]=(if(checked) "[x]" else "[ ]")+line.drop(3)
                                        onToggle(e.copy(body=lines.joinToString("\n")),e.done)
                                    })
                                    Text(line.drop(3),style=MaterialTheme.typography.bodySmall)
                                } else if(line.isNotBlank()) Text(line,style=MaterialTheme.typography.bodySmall)
                            }
                        } else if(e.body.isNotBlank()) Text(if(e.kind=="voice") "Rekaman suara tersimpan" else if(e.kind=="photo") "Foto memo tersimpan" else e.body,maxLines=3,style=MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick={onEdit(e)}){Icon(Icons.Outlined.Edit,"Edit")}
                    IconButton(onClick={onDelete(e)}){Icon(Icons.Outlined.DeleteOutline,"Hapus")}
                }
            }
        }
    }
}

private fun habitStreakStats(dates:Set<String>,frequency:String,weeklyTarget:Int):Pair<Int,Int> {
    fun periodStart(date:String):Calendar {
        val parsed=SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(date) ?: Date()
        return Calendar.getInstance().apply {
            time=parsed
            set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
            when(frequency) {
                "Mingguan" -> set(Calendar.DAY_OF_WEEK,firstDayOfWeek)
                "Bulanan" -> set(Calendar.DAY_OF_MONTH,1)
            }
        }
    }
    val counts=dates.groupingBy { SimpleDateFormat("yyyy-MM-dd",Locale.US).format(periodStart(it).time) }.eachCount()
    val successful=counts.filter { (_,count) -> count >= if(frequency=="Mingguan") weeklyTarget.coerceIn(1,7) else 1 }.keys
    fun shift(date:String,amount:Int):String {
        val c=periodStart(date)
        when(frequency) { "Mingguan"->c.add(Calendar.WEEK_OF_YEAR,amount); "Bulanan"->c.add(Calendar.MONTH,amount); else->c.add(Calendar.DAY_OF_YEAR,amount) }
        return SimpleDateFormat("yyyy-MM-dd",Locale.US).format(c.time)
    }
    var current=0
    var cursor=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(periodStart(today()).time)
    if(cursor !in successful) cursor=shift(cursor,-1)
    while(cursor in successful && current<3650) { current++;cursor=shift(cursor,-1) }
    var best=0
    successful.forEach { start ->
        var run=1
        var next=shift(start,1)
        while(next in successful && run<3650) { run++;next=shift(next,1) }
        if(run>best) best=run
    }
    return current to best
}

private fun habitSuccessRate(dates:Set<String>,frequency:String,weeklyTarget:Int,todayDate:String):Float {
    val parser=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { isLenient=false }
    fun parsed(date:String):Calendar = Calendar.getInstance().apply {
        time=parser.parse(date) ?: Date()
        set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
    }
    return when(frequency) {
        "Mingguan" -> {
            val target=weeklyTarget.coerceIn(1,7)
            val current=parsed(todayDate).apply { set(Calendar.DAY_OF_WEEK,firstDayOfWeek) }
            val successful=(0..3).count { offset ->
                val start=(current.clone() as Calendar).apply { add(Calendar.WEEK_OF_YEAR,-offset) }
                val end=(start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR,7) }
                dates.count { date -> val value=parsed(date); !value.before(start) && value.before(end) } >= target
            }
            successful/4f
        }
        "Bulanan" -> {
            val current=parsed(todayDate).apply { set(Calendar.DAY_OF_MONTH,1) }
            val successful=(0..11).count { offset ->
                val month=(current.clone() as Calendar).apply { add(Calendar.MONTH,-offset) }
                dates.any { date ->
                    val value=parsed(date)
                    value.get(Calendar.YEAR)==month.get(Calendar.YEAR) && value.get(Calendar.MONTH)==month.get(Calendar.MONTH)
                }
            }
            successful/12f
        }
        else -> {
            val recent=(0..29).map { offset -> parsed(todayDate).apply { add(Calendar.DAY_OF_YEAR,-offset) } }
            val completed=recent.count { day -> dates.any { it==parser.format(day.time) } }
            completed/30f
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarMonthView(
    entries:List<Entry>,
    selectedDate:String,
    onDateSelected:(String)->Unit,
    onEdit:(Entry)->Unit,
    onToggle:(Entry,Boolean)->Unit,
    onDelete:(Entry)->Unit
) {
    val context=androidx.compose.ui.platform.LocalContext.current
    var mode by remember { mutableStateOf("Bulan") }
    var category by remember { mutableStateOf("Semua") }
    val parser=remember { SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { isLenient=false } }
    val selected=remember(selectedDate) { runCatching { parser.parse(selectedDate) }.getOrNull() ?: Date() }
    val month=Calendar.getInstance().apply { time=selected;set(Calendar.DAY_OF_MONTH,1) }
    val year=month.get(Calendar.YEAR)
    val monthIndex=month.get(Calendar.MONTH)
    val monthTitle=SimpleDateFormat("MMMM yyyy",Locale("id","ID")).format(month.time)
    val daysInMonth=month.getActualMaximum(Calendar.DAY_OF_MONTH)
    val offset=(month.get(Calendar.DAY_OF_WEEK)-month.firstDayOfWeek+7)%7
    val cells=(0 until offset).map { 0 }+(1..daysInMonth).toList()
    val weekdayLabels=(0..6).map { dayOffset ->
        Calendar.getInstance(Locale("id","ID")).apply {
            set(Calendar.DAY_OF_WEEK,month.firstDayOfWeek)
            add(Calendar.DAY_OF_WEEK,dayOffset)
        }.let { SimpleDateFormat("EEE",Locale("id","ID")).format(it.time).replaceFirstChar { c->c.uppercase() } }
    }
    val filteredEntries=entries.filter { category=="Semua" || it.kind==when(category){"Tasks"->"task";"Goals"->"goal";else->"important"} }
    val dayEvents=filteredEntries.filter { it.due==selectedDate }
    val weekEvents=filteredEntries.filter { it.due.isNotBlank() && weekContains(it.due,selectedDate) }
    Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth()) {
            Text("Kalender agenda",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            TextButton(onClick={
                val c=Calendar.getInstance().apply { time=selected }
                DatePickerDialog(context,{_,y,m,d->onDateSelected(String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d))},year,monthIndex,selected.let { Calendar.getInstance().apply { time=it }.get(Calendar.DAY_OF_MONTH) }).show()
            }) { Icon(Icons.Outlined.CalendarMonth,null);Text("Pilih tanggal") }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp),modifier=Modifier.fillMaxWidth()) {
            listOf("Hari","Minggu","Bulan").forEach { item -> FilterChip(selected=mode==item,onClick={mode=item},label={Text(item)}) }
        }
        if(mode=="Bulan") {
            Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
                IconButton(onClick={val c=Calendar.getInstance().apply{time=selected;set(Calendar.DAY_OF_MONTH,1);add(Calendar.MONTH,-1)};onDateSelected(parser.format(c.time))}) { Icon(Icons.Outlined.ChevronLeft,"Bulan sebelumnya") }
                Text(monthTitle.replaceFirstChar { it.uppercase() },Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                IconButton(onClick={val c=Calendar.getInstance().apply{time=selected;set(Calendar.DAY_OF_MONTH,1);add(Calendar.MONTH,1)};onDateSelected(parser.format(c.time))}) { Icon(Icons.Outlined.ChevronRight,"Bulan berikutnya") }
            }
            Row(Modifier.fillMaxWidth()) {
                weekdayLabels.forEach { Text(it,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        if(day==0) Spacer(Modifier.weight(1f).height(48.dp))
                        else {
                            val date=String.format(Locale.US,"%04d-%02d-%02d",year,monthIndex+1,day)
                            val hasEvents=filteredEntries.any { it.due==date }
                            val isSelected=date==selectedDate
                            Column(Modifier.weight(1f).height(48.dp).padding(2.dp).clip(RoundedCornerShape(8.dp)).background(if(isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface).clickable { onDateSelected(date) },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                                Text(day.toString(),color=if(isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,style=MaterialTheme.typography.bodyMedium)
                                if(hasEvents) Box(Modifier.size(5.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary))
                            }
                        }
                    }
                    repeat(7-week.size) { Spacer(Modifier.weight(1f).height(48.dp)) }
                }
            }
        } else {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(if(mode=="Hari") "Agenda harian" else "Agenda mingguan",Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                TextButton(onClick={val c=Calendar.getInstance().apply{time=selected;add(Calendar.DAY_OF_YEAR,if(mode=="Hari") -1 else -7)};onDateSelected(parser.format(c.time))}) { Icon(Icons.Outlined.ChevronLeft,null) }
                TextButton(onClick={val c=Calendar.getInstance().apply{time=selected;add(Calendar.DAY_OF_YEAR,if(mode=="Hari") 1 else 7)};onDateSelected(parser.format(c.time))}) { Icon(Icons.Outlined.ChevronRight,null) }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("Semua","Tasks","Goals","Important").forEach { item -> FilterChip(selected=category==item,onClick={category=item},label={Text(item)}) }
        }
        Text(if(mode=="Bulan") "Agenda · $selectedDate" else if(mode=="Hari") "Agenda · $selectedDate" else "Agenda minggu terpilih",style=MaterialTheme.typography.titleMedium)
        val visible=if(mode=="Minggu") weekEvents else dayEvents
        if(visible.isEmpty()) Text("Tidak ada agenda pada periode ini.",color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=12.dp))
        else EntryList(visible,{onEdit(it)},onToggle,{onDelete(it)})
    }
}

@Composable
private fun HabitScreen(habits:List<Entry>,db:KeepDb,onEdit:(Entry)->Unit,onDelete:(Entry)->Unit,onChanged:()->Unit) {
    var refreshKey by remember { mutableIntStateOf(0) }
    val allLogs=remember(habits,refreshKey) { habits.associate { it.id to db.habitDates(it.id).toSet() } }
    val todayDate=today()
    if(habits.isEmpty()) EmptyState("Belum ada kebiasaan","Tekan + untuk membuat habit pertama.")
    else LazyColumn(contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        items(habits,key={it.id}) { habit ->
            val dates=allLogs[habit.id].orEmpty()
            val doneToday=todayDate in dates
            val recent=(0..29).map { offset -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR,-offset) }.let { SimpleDateFormat("yyyy-MM-dd",Locale.US).format(it.time) } }
            val completedRecent=recent.count { it in dates }
            val weeklyDone=dates.count { weekContains(it,todayDate) }
            val streakStats=habitStreakStats(dates,habit.repeat,habit.priority)
            val streak=streakStats.first
            val bestStreak=streakStats.second
            val successRate=habitSuccessRate(dates,habit.repeat,habit.priority,todayDate).coerceIn(0f,1f)
            val successLabel=when(habit.repeat) { "Mingguan"->"4 minggu"; "Bulanan"->"12 bulan"; else->"30 hari" }
            val initialMonth=Calendar.getInstance()
            var displayedYear by remember(habit.id) { mutableIntStateOf(initialMonth.get(Calendar.YEAR)) }
            var displayedMonth by remember(habit.id) { mutableIntStateOf(initialMonth.get(Calendar.MONTH)) }
            val monthStart=Calendar.getInstance().apply { set(displayedYear,displayedMonth,1); set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0) }
            val daysInMonth=monthStart.getActualMaximum(Calendar.DAY_OF_MONTH)
            val mondayOffset=(monthStart.get(Calendar.DAY_OF_WEEK)+5)%7
            val monthCells:List<String?> = List(mondayOffset) { null } + (1..daysInMonth).map { day -> String.format(Locale.US,"%04d-%02d-%02d",displayedYear,displayedMonth+1,day) }
            val monthLabel=SimpleDateFormat("MMMM yyyy",Locale("id","ID")).format(monthStart.time)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(habit.title,fontWeight=FontWeight.SemiBold)
                            Text("${habit.repeat} · ${dates.size} kali selesai",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Checkbox(checked=doneToday,onCheckedChange={ checked -> db.setHabitDone(habit.id,todayDate,checked);refreshKey++;onChanged() })
                        IconButton(onClick={onEdit(habit)}) { Icon(Icons.Outlined.Edit,"Edit habit") }
                        IconButton(onClick={onDelete(habit)}) { Icon(Icons.Outlined.DeleteOutline,"Hapus habit") }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text("Streak: $streak periode",style=MaterialTheme.typography.bodySmall)
                        Text("Terbaik: $bestStreak periode",style=MaterialTheme.typography.bodySmall)
                        Text("$successLabel: ${String.format(Locale.US,"%.0f%%",successRate*100)}",style=MaterialTheme.typography.bodySmall)
                    }
                    LinearProgressIndicator(progress=successRate,modifier=Modifier.fillMaxWidth())
                    if(habit.repeat=="Mingguan") Text("Target minggu ini: $weeklyDone/${habit.priority.coerceIn(1,7)} hari")
                    Text("Grafik aktivitas 7 hari",style=MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth().height(76.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.Bottom) {
                        recent.take(7).asReversed().forEach { date ->
                            val marked=date in dates
                            Column(Modifier.weight(1f).fillMaxHeight(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Bottom) {
                                Surface(modifier=Modifier.fillMaxWidth(0.58f).height(if(marked) 48.dp else 7.dp),shape=RoundedCornerShape(topStart=4.dp,topEnd=4.dp),color=if(marked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant) {}
                                Text(date.substring(8,10),style=MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    HorizontalDivider()
                    Text("Kalender riwayat",style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        IconButton(onClick={
                            val c=Calendar.getInstance().apply { set(displayedYear,displayedMonth,1);add(Calendar.MONTH,-1) }
                            displayedYear=c.get(Calendar.YEAR);displayedMonth=c.get(Calendar.MONTH)
                        }) { Icon(Icons.Outlined.ChevronLeft,"Bulan sebelumnya") }
                        Text(monthLabel,Modifier.weight(1f),fontWeight=FontWeight.Medium)
                        IconButton(onClick={
                            val c=Calendar.getInstance().apply { set(displayedYear,displayedMonth,1);add(Calendar.MONTH,1) }
                            displayedYear=c.get(Calendar.YEAR);displayedMonth=c.get(Calendar.MONTH)
                        }) { Icon(Icons.Outlined.ChevronRight,"Bulan berikutnya") }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        listOf("Sen","Sel","Rab","Kam","Jum","Sab","Min").forEach { day -> Box(Modifier.weight(1f),contentAlignment=Alignment.Center) { Text(day,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) } }
                    }
                    monthCells.chunked(7).forEach { week ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
                            week.forEach { date ->
                                if(date==null) Spacer(Modifier.weight(1f).height(38.dp))
                                else {
                                    val day=date.substring(8,10).toInt()
                                    val marked=date in dates
                                    Surface(
                                        modifier=Modifier.weight(1f).height(38.dp).padding(1.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                            db.setHabitDone(habit.id,date,!marked);refreshKey++;onChanged()
                                        },
                                        shape=RoundedCornerShape(8.dp),
                                        color=if(marked) MaterialTheme.colorScheme.primary else if(date==todayDate) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Box(contentAlignment=Alignment.Center) {
                                            Text(day.toString(),style=MaterialTheme.typography.bodySmall,color=if(marked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                }
                            }
                            repeat(7-week.size) { Spacer(Modifier.weight(1f).height(38.dp)) }
                        }
                    }
                    Text("Ketuk tanggal untuk menambah atau menghapus catatan penyelesaian.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Riwayat tercatat",style=MaterialTheme.typography.labelMedium)
                    if(dates.isEmpty()) Text("Belum ada riwayat.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    else dates.sortedDescending().take(12).forEach { date ->
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Text(date,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                            TextButton(onClick={db.setHabitDone(habit.id,date,false);refreshKey++;onChanged()}) { Text("Hapus") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryEditor(existing: Entry?, kind: String, onCancel:()->Unit, onSave:(Entry)->Unit) {
    val context= androidx.compose.ui.platform.LocalContext.current
    val type=existing?.kind ?: kind
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var body by remember(existing) { mutableStateOf(existing?.body ?: "") }
    var due by remember(existing) { mutableStateOf(existing?.due ?: if(kind=="task" || kind=="important" || kind=="goal") today() else "") }
    var priority by remember(existing) { mutableIntStateOf(existing?.priority ?: 2) }
    var repeat by remember(existing) { mutableStateOf(existing?.repeat ?: if(kind=="habit") "Harian" else "Tidak") }
    var done by remember(existing) { mutableStateOf(existing?.done ?: false) }
    var reminder by remember(existing) { mutableStateOf(existing?.reminder ?: false) }
    var reminderTime by remember(existing) { mutableStateOf(existing?.reminderTime ?: "09:00") }
    var validation by remember(existing) { mutableStateOf("") }
    val label=when(type) {"task"->"Tugas";"note"->"Catatan";"habit"->"Kebiasaan";"goal"->"Target";"important"->"Tanggal penting";"journal"->"Daily Journal";"voice"->"Voice Memo";"photo"->"Photo Memo";else->"Brain dump"}
    val dateRequired=type=="task" || type=="important" || type=="goal" || type=="journal"
    AlertDialog(onDismissRequest=onCancel,title={Text(if(existing==null) "Tambah $label" else "Edit $label")},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title,{title=it;validation=""},label={Text("Judul")},singleLine=true)
            if(type!="voice" && type!="photo") {
                OutlinedTextField(body,{body=it},label={Text(if(type=="note") "Isi catatan / checklist" else "Deskripsi (opsional)")},minLines=2)
                if(type=="note") TextButton(onClick={body=if(body.isBlank()) "[ ] " else body.trimEnd()+"\n[ ] "}) { Text("Tambah item checklist") }
            } else {
                Text(if(type=="voice") "File rekaman dikelola otomatis oleh aplikasi." else "File foto dikelola otomatis oleh aplikasi.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(dateRequired) {
                OutlinedTextField(due,{due=it;validation=""},label={Text("Tanggal (YYYY-MM-DD)")},singleLine=true)
                TextButton(onClick={
                    val c=Calendar.getInstance()
                    try { val parts=due.split("-"); if(parts.size==3) { c.set(parts[0].toInt(),parts[1].toInt()-1,parts[2].toInt()) } } catch(_:Exception) {}
                    DatePickerDialog(context,{_,y,m,d->due=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d);validation=""},c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show()
                }) { Text("Pilih tanggal") }
            }
            if(type=="task") {
                Text("Prioritas")
                Row { (1..3).forEach { p->FilterChip(selected=priority==p,onClick={priority=p},label={Text(when(p){1->"Rendah";2->"Normal";else->"Tinggi"})},modifier=Modifier.padding(end=4.dp)) } }
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=!expanded}) {
                    OutlinedTextField(repeat,{repeat=it},readOnly=true,label={Text("Pengulangan")},modifier=Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
                        listOf("Tidak","Harian","Mingguan","Bulanan").forEach { r->DropdownMenuItem(text={Text(r)},onClick={repeat=r;expanded=false}) }
                    }
                }
            }
            if(type=="task" || type=="goal" || type=="important") {
                Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(reminder,{reminder=it});Text("Aktifkan pengingat") }
                if(reminder) {
                    OutlinedTextField(reminderTime,{reminderTime=it},label={Text("Jam alarm (HH:mm)")},singleLine=true)
                    TextButton(onClick={
                        val p=reminderTime.split(":"); val h=p.getOrNull(0)?.toIntOrNull() ?: 9; val m=p.getOrNull(1)?.toIntOrNull() ?: 0
                        TimePickerDialog(context,{_,hour,minute->reminderTime=String.format(Locale.US,"%02d:%02d",hour,minute);validation=""},h,m,true).show()
                    }) { Text("Pilih jam") }
                }
            }
            if(type=="habit") {
                var habitExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded=habitExpanded,onExpandedChange={habitExpanded=!habitExpanded}) {
                    OutlinedTextField(repeat,{repeat=it},readOnly=true,label={Text("Frekuensi habit")},modifier=Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded=habitExpanded,onDismissRequest={habitExpanded=false}) {
                        listOf("Harian","Mingguan","Bulanan").forEach { value -> DropdownMenuItem(text={Text(value)},onClick={repeat=value;habitExpanded=false}) }
                    }
                }
                if(repeat=="Mingguan") {
                    Text("Target mingguan: $priority hari")
                    Slider(value=priority.coerceIn(1,7).toFloat(),onValueChange={priority=it.toInt().coerceIn(1,7)},valueRange=1f..7f,steps=5)
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(checked=reminder,onCheckedChange={ reminder=it; if(it && due.isBlank()) due=today() })
                    Text("Aktifkan pengingat habit")
                }
                if(reminder) {
                    OutlinedTextField(due,{due=it;validation=""},label={Text("Mulai tanggal (YYYY-MM-DD)")},singleLine=true)
                    TextButton(onClick={
                        val c=Calendar.getInstance()
                        try { val parts=due.split("-"); if(parts.size==3) c.set(parts[0].toInt(),parts[1].toInt()-1,parts[2].toInt()) } catch(_:Exception) {}
                        DatePickerDialog(context,{_,y,m,d->due=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d);validation=""},c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show()
                    }) { Text("Pilih tanggal mulai") }
                    OutlinedTextField(reminderTime,{reminderTime=it;validation=""},label={Text("Jam alarm (HH:mm)")},singleLine=true)
                    TextButton(onClick={
                        val p=reminderTime.split(":"); val h=p.getOrNull(0)?.toIntOrNull() ?: 9; val m=p.getOrNull(1)?.toIntOrNull() ?: 0
                        TimePickerDialog(context,{_,hour,minute->reminderTime=String.format(Locale.US,"%02d:%02d",hour,minute);validation=""},h,m,true).show()
                    }) { Text("Pilih jam") }
                    Text("Pengingat mengikuti frekuensi habit: $repeat.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if(validation.isNotBlank()) Text(validation,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        }
    },confirmButton={TextButton(enabled=title.isNotBlank(),onClick={
        val dateValid=try { val f=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { isLenient=false }; f.parse(due)?.let { f.format(it)==due }==true } catch(_:Exception){false}
        val timeValid=try { val p=reminderTime.split(":"); p.size==2 && p[0].toInt() in 0..23 && p[1].toInt() in 0..59 } catch(_:Exception){false}
        when {
            title.isBlank()->validation="Judul wajib diisi"
            dateRequired && !dateValid->validation="Tanggal tidak valid. Gunakan YYYY-MM-DD."
            reminder && (!dateValid || !timeValid)->validation="Tanggal atau jam pengingat tidak valid"
            (type=="voice" || type=="photo") && (existing==null || existing.body.isBlank() || !File(existing.body).isFile || File(existing.body).length()<=0L)->validation="File media tidak ditemukan atau kosong. Tambahkan ulang media tersebut."
            else->onSave(Entry(existing?.id ?: 0,type,title.trim(),if(type=="voice" || type=="photo") existing?.body.orEmpty() else body.trim(),due.trim(),priority,done,if(type=="habit" && repeat=="Tidak") "Harian" else repeat,reminder,reminderTime))
        }
    }){Text("Simpan")}},dismissButton={TextButton(onClick=onCancel){Text("Batal")}})
}
private fun nextDate(date:String, repeat:String):String {
    return try {
        val f=SimpleDateFormat("yyyy-MM-dd",Locale.US); val d=f.parse(date) ?: Date()
        val c=Calendar.getInstance().apply{time=d}
        when(repeat){"Harian"->c.add(Calendar.DAY_OF_YEAR,1);"Mingguan"->c.add(Calendar.WEEK_OF_YEAR,1);"Bulanan"->c.add(Calendar.MONTH,1)}
        f.format(c.time)
    } catch(_:Exception){today()}
}
private fun weekContains(date:String, reference:String):Boolean {
    return try {
        val f=SimpleDateFormat("yyyy-MM-dd",Locale.US)
        val target=Calendar.getInstance().apply{time=f.parse(date)!!}
        val now=Calendar.getInstance().apply{time=f.parse(reference)!!}
        target.get(Calendar.YEAR)==now.get(Calendar.YEAR) && target.get(Calendar.WEEK_OF_YEAR)==now.get(Calendar.WEEK_OF_YEAR)
    } catch(_:Exception){false}
}


private data class GlobalHoliday(val date:String,val localName:String,val name:String,val countryCode:String)
private val holidayCountries = listOf("ID","US","GB","JP","SG","MY","TH","AU","CA","DE","FR","IN","BR","KR","CN","NZ","PH","IT","ES","NL","SA","AE")

private fun fetchAvailableCountries(callback:(List<String>)->Unit) {
    Thread {
        try {
            val connection=(URL("https://date.nager.at/api/v3/AvailableCountries").openConnection() as HttpURLConnection).apply { connectTimeout=12000;readTimeout=12000 }
            val array=JSONArray(connection.inputStream.bufferedReader().use{it.readText()})
            val codes=(0 until array.length()).map { array.getJSONObject(it).optString("countryCode") }.filter{it.length==2}.distinct().sorted()
            connection.disconnect()
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(codes) }
        } catch(_:Exception) {}
    }.start()
}

private fun readHolidayCache(context:Context,country:String,year:Int):Pair<List<GlobalHoliday>,Long?> {
    return try {
        val raw=context.getSharedPreferences("keeplife_holidays",Context.MODE_PRIVATE).getString("${country}_${year}",null) ?: return emptyList<GlobalHoliday>() to null
        val root=JSONObject(raw)
        val array=root.getJSONArray("holidays")
        val data=(0 until array.length()).map { i ->
            val item=array.getJSONObject(i)
            GlobalHoliday(item.optString("date"),item.optString("localName"),item.optString("name"),item.optString("countryCode",country))
        }
        data to root.optLong("savedAt").takeIf { it>0L }
    } catch(_:Exception) { emptyList<GlobalHoliday>() to null }
}

private fun saveHolidayCache(context:Context,country:String,year:Int,holidays:List<GlobalHoliday>) {
    val array=JSONArray()
    holidays.forEach { item ->
        array.put(JSONObject().put("date",item.date).put("localName",item.localName).put("name",item.name).put("countryCode",item.countryCode))
    }
    val payload=JSONObject().put("savedAt",System.currentTimeMillis()).put("holidays",array)
    context.getSharedPreferences("keeplife_holidays",Context.MODE_PRIVATE).edit().putString("${country}_${year}",payload.toString()).apply()
}

private fun fetchGlobalHolidays(country:String, year:Int, callback:(List<GlobalHoliday>,String?)->Unit) {
    Thread {
        var connection: HttpURLConnection? = null
        try {
            connection=(URL("https://date.nager.at/api/v3/PublicHolidays/$year/$country").openConnection() as HttpURLConnection).apply { requestMethod="GET";connectTimeout=12000;readTimeout=12000 }
            val array=JSONArray(connection.inputStream.bufferedReader().use{it.readText()})
            val data=(0 until array.length()).map { i -> val o=array.getJSONObject(i);GlobalHoliday(o.optString("date"),o.optString("localName"),o.optString("name"),o.optString("countryCode",country)) }
            android.os.Handler(android.os.Looper.getMainLooper()).post { callback(data,null) }
        } catch(e:Exception) { android.os.Handler(android.os.Looper.getMainLooper()).post { callback(emptyList(),e.message ?: "Gagal sinkron") } }
        finally { connection?.disconnect() }
    }.start()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlobalCalendarEvents() {
    val context=androidx.compose.ui.platform.LocalContext.current
    var country by remember { mutableStateOf("ID") }
    var countryOptions by remember { mutableStateOf(holidayCountries) }
    var expanded by remember { mutableStateOf(false) }
    var holidays by remember { mutableStateOf<List<GlobalHoliday>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var lastSynced by remember { mutableStateOf<Long?>(null) }
    val year=Calendar.getInstance().get(Calendar.YEAR)
    fun sync() {
        loading=true
        error=null
        fetchGlobalHolidays(country,year) { data,err ->
            if(err==null) {
                holidays=data
                lastSynced=System.currentTimeMillis()
                saveHolidayCache(context,country,year,data)
            } else {
                error=err
                if(holidays.isEmpty()) {
                    val cached=readHolidayCache(context,country,year)
                    holidays=cached.first
                    lastSynced=cached.second
                }
            }
            loading=false
        }
    }
    LaunchedEffect(Unit) { fetchAvailableCountries { if(it.isNotEmpty()) countryOptions=it } }
    LaunchedEffect(country,year) {
        val cached=readHolidayCache(context,country,year)
        holidays=cached.first
        lastSynced=cached.second
        sync()
    }
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        Text("Kalender global · $year",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
        Text("Hari libur nasional berdasarkan negara.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=!expanded}) {
            OutlinedTextField(country,{country=it},readOnly=true,label={Text("Negara (kode ISO)")},trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(expanded)},modifier=Modifier.menuAnchor().fillMaxWidth())
            ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) { countryOptions.forEach { code->DropdownMenuItem(text={Text(code)},onClick={country=code;expanded=false}) } }
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Button(onClick={sync()},enabled=!loading) { Icon(Icons.Outlined.Sync,null);Spacer(Modifier.width(5.dp));Text("Sinkronkan") }
        }
        if(loading && holidays.isEmpty()) LoadingState("Memuat hari libur nasional…")
        if(error!=null && holidays.isEmpty()) ErrorState("Gagal memuat hari libur: ${error}") { sync() }
        if(holidays.isNotEmpty() && lastSynced!=null) {
            val label=SimpleDateFormat("dd MMM yyyy, HH:mm",Locale("id","ID")).format(Date(lastSynced!!))
            Text(if(error!=null) "Mode offline · data tersimpan $label" else "Terakhir diperbarui $label",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        holidays.forEach { h -> ListItem(headlineContent={Text(h.localName.ifBlank{h.name})},supportingContent={Text("${h.date} · ${h.name}")},leadingContent={Icon(Icons.Outlined.Public,null)});HorizontalDivider() }
        if(!loading && error==null && holidays.isEmpty()) EmptyState("Data hari libur tidak ditemukan","Coba pilih negara lain atau sinkronkan kembali.")
    }
}

@Composable
private fun JournalScreen(entries:List<Entry>,onEdit:(Entry)->Unit,onDelete:(Entry)->Unit,onSaveMedia:(String,String,String)->Unit) {
    val context=androidx.compose.ui.platform.LocalContext.current
    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var outputPath by remember { mutableStateOf<String?>(null) }
    val requestMic=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted) try {
            val file=File(context.filesDir,"voice_${System.currentTimeMillis()}.m4a")
            val r=if(Build.VERSION.SDK_INT>=31) MediaRecorder(context) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC);r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);r.setOutputFile(file.absolutePath);r.prepare();r.start()
            recorder=r;outputPath=file.absolutePath;recording=true
        } catch(e:Exception) { android.widget.Toast.makeText(context,"Gagal merekam: ${e.message}",android.widget.Toast.LENGTH_LONG).show() }
    }
    val pickPhoto=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) try {
            val file=File(context.filesDir,"photo_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input->file.outputStream().use{input.copyTo(it)} }
            onSaveMedia("photo","Photo memo ${today()}",file.absolutePath)
        } catch(e:Exception) { android.widget.Toast.makeText(context,"Gagal menyimpan foto",android.widget.Toast.LENGTH_LONG).show() }
    }
    DisposableEffect(Unit) { onDispose { if(recording) try { recorder?.stop();recorder?.release() } catch(_:Exception) {} } }
    Column(Modifier.fillMaxSize()) {
        Text("Daily Journal & Memo",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,modifier=Modifier.padding(16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Button(onClick={onEdit(Entry(kind="journal",title="Journal ${today()}",due=today()))},modifier=Modifier.weight(1f)) { Icon(Icons.Outlined.EditNote,null);Spacer(Modifier.width(5.dp));Text("Tulis jurnal") }
            OutlinedButton(onClick={if(recording) {
                try { recorder?.stop();recorder?.release();recorder=null;recording=false;outputPath?.let{onSaveMedia("voice","Voice memo ${today()}",it)} } catch(_:Exception) { recording=false;android.widget.Toast.makeText(context,"Rekaman gagal atau terlalu singkat",android.widget.Toast.LENGTH_SHORT).show() }
            } else requestMic.launch(Manifest.permission.RECORD_AUDIO)},modifier=Modifier.weight(1f)) { Icon(if(recording) Icons.Outlined.Stop else Icons.Outlined.Mic,null);Spacer(Modifier.width(5.dp));Text(if(recording) "Stop" else "Voice memo") }
        }
        OutlinedButton(onClick={pickPhoto.launch("image/*")},modifier=Modifier.fillMaxWidth().padding(12.dp)) { Icon(Icons.Outlined.AddAPhoto,null);Spacer(Modifier.width(6.dp));Text("Tambah Photo Memo") }
        if(recording) Text("Sedang merekam…",color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(horizontal=16.dp))
        if(entries.isEmpty()) EmptyState("Belum ada jurnal atau memo","Buat catatan harian, rekam suara, atau tambahkan foto.")
        else LazyColumn(contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(entries,key={it.id}) { e ->
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Icon(when(e.kind){"voice"->Icons.Outlined.GraphicEq;"photo"->Icons.Outlined.Image;else->Icons.Outlined.Book},null);Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)){Text(e.title,fontWeight=FontWeight.SemiBold);Text(e.due,style=MaterialTheme.typography.bodySmall)}
                        IconButton(onClick={onEdit(e)}){Icon(Icons.Outlined.Edit,"Edit")}
                        IconButton(onClick={onDelete(e)}){Icon(Icons.Outlined.DeleteOutline,"Hapus")}
                    }
                    if(e.kind=="journal" && e.body.isNotBlank()) Text(e.body)
                    if(e.kind=="voice") {
                        OutlinedButton(onClick={ try { val player=MediaPlayer(); player.setDataSource(e.body); player.setOnCompletionListener { it.release() }; player.prepare(); player.start() } catch(_:Exception) { android.widget.Toast.makeText(context,"Audio tidak dapat diputar",android.widget.Toast.LENGTH_SHORT).show() } }) { Icon(Icons.Outlined.PlayArrow,null); Text("Putar rekaman") }
                    }
                    if(e.kind=="photo") {
                        val bitmap=remember(e.body) { BitmapFactory.decodeFile(e.body)?.asImageBitmap() }
                        if(bitmap!=null) Image(bitmap=bitmap,contentDescription=e.title,modifier=Modifier.fillMaxWidth().height(190.dp),contentScale=ContentScale.Crop)
                        else Text("File foto tidak ditemukan di penyimpanan aplikasi.")
                    }
                } }
            }
        }
    }
}
