package at.noodlefun.checklist.data

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Lokale Datenhaltung (JSON-Dateien im App-Speicher, funktioniert offline).
 * Eintraege werden nach dem Speichern nicht mehr geaendert; Korrekturen sind neue Eintraege.
 */
class Store(context: Context) {

    private val prefs = context.getSharedPreferences("checklist", Context.MODE_PRIVATE)
    private val dir: File = context.filesDir
    private val entriesFile = File(dir, "entries.json")
    private val listsFile = File(dir, "lists.json")
    private val sigDir = File(dir, "signatures").apply { mkdirs() }

    /** Alle Eintraege inkl. geloeschter (Markierung fuer die Synchronisierung). */
    private var allEntries: List<Entry> = loadEntries()
    private val _entries = MutableStateFlow(allEntries.filter { !it.deleted })
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    /** Wird nach jeder lokalen Aenderung aufgerufen (loest die Synchronisierung aus). */
    var onChange: (() -> Unit)? = null

    private val _lists = MutableStateFlow(loadLists())
    val lists: StateFlow<Map<String, List<ManagedItem>>> = _lists.asStateFlow()

    var lastName: String
        get() = prefs.getString("lastName", "") ?: ""
        set(v) { prefs.edit().putString("lastName", v).apply() }

    // ---------- Eintraege ----------

    @Synchronized
    fun addEntry(formId: String, values: Map<String, String>, name: String, signature: Bitmap?): Entry {
        val id = UUID.randomUUID().toString()
        if (signature != null) {
            File(sigDir, "$id.png").outputStream().use { signature.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val now = System.currentTimeMillis()
        val entry = Entry(id, formId, now, values, name.trim(), updatedAt = now)
        commitEntries(allEntries + entry)
        lastName = name.trim()
        onChange?.invoke()
        return entry
    }

    /** Aendert einen Eintrag (Zeitpunkt bleibt); die Aenderung wird im Eintrag vermerkt. */
    @Synchronized
    fun updateEntry(id: String, values: Map<String, String>, name: String, signature: Bitmap?) {
        val old = allEntries.firstOrNull { it.id == id && !it.deleted } ?: return
        if (signature != null) {
            File(sigDir, "$id.png").outputStream().use { signature.compress(Bitmap.CompressFormat.PNG, 100, it) }
            sigUploaded = sigUploaded - id
        }
        val now = System.currentTimeMillis()
        val v = LinkedHashMap(values)
        v["_origSigner"] = old.values["_origSigner"] ?: old.signerName
        v["_editedAt"] = now.toString()
        val updated = Entry(old.id, old.formId, old.timeMillis, v, name.trim(), updatedAt = maxOf(now, old.updatedAt + 1))
        commitEntries(allEntries.map { if (it.id == id) updated else it })
        lastName = name.trim()
        onChange?.invoke()
    }

    @Synchronized
    fun deleteEntry(id: String) {
        val now = System.currentTimeMillis()
        File(sigDir, "$id.png").delete()
        commitEntries(allEntries.map { if (it.id == id) it.copy(deleted = true, updatedAt = maxOf(now, it.updatedAt + 1)) else it })
        onChange?.invoke()
    }

    fun signatureFile(entryId: String): File? = File(sigDir, "$entryId.png").takeIf { it.exists() }

    /** Nur fuer Tests: loescht alle Eintraege und Unterschriften (Listen bleiben). */
    @Synchronized
    fun deleteAllEntries() {
        val now = System.currentTimeMillis()
        sigDir.listFiles()?.forEach { it.delete() }
        commitEntries(allEntries.map { if (it.deleted) it else it.copy(deleted = true, updatedAt = maxOf(now, it.updatedAt + 1)) })
        onChange?.invoke()
    }

    private fun commitEntries(list: List<Entry>) {
        allEntries = list
        saveEntries(list)
        _entries.value = list.filter { !it.deleted }
    }

    fun entriesOf(formId: String): List<Entry> =
        _entries.value.filter { it.formId == formId }.sortedBy { it.timeMillis }

    // ---------- Listen ----------

    fun items(key: String): List<ManagedItem> = _lists.value[key].orEmpty()

    @Synchronized
    fun saveItem(key: String, item0: ManagedItem) {
        val item = item0.copy(updatedAt = System.currentTimeMillis())
        val current = _lists.value[key].orEmpty()
        val updated = if (current.any { it.id == item.id }) {
            current.map { if (it.id == item.id) item else it }
        } else {
            current + item
        }
        val all = _lists.value + (key to updated)
        saveLists(all)
        _lists.value = all
        onChange?.invoke()
    }

    /**
     * "Loescht" einen Eintrag aus Listen und Formularen. Intern bleibt er als ausgeblendeter Eintrag
     * erhalten, damit bisherige Aufzeichnungen und PDFs weiterhin den Namen zeigen.
     */
    @Synchronized
    fun deleteItem(key: String, id: String) {
        val now = System.currentTimeMillis()
        val current = _lists.value[key].orEmpty()
        val updated = current.map {
            if (it.id == id) it.copy(active = false, attrs = it.attrs + ("deleted" to "1"), updatedAt = now) else it
        }
        val all = _lists.value + (key to updated)
        saveLists(all)
        _lists.value = all
        onChange?.invoke()
    }

    fun newItemId(key: String): String = key.take(3) + UUID.randomUUID().toString().take(8)

    // ---------- Synchronisierung ----------

    var syncUrl: String
        get() = prefs.getString("syncUrl", "") ?: ""
        set(v) { prefs.edit().putString("syncUrl", v).apply() }
    var syncToken: String
        get() = prefs.getString("syncToken", "") ?: ""
        set(v) { prefs.edit().putString("syncToken", v).apply() }
    /** Cursor des Servers (naechster Abruf beginnt hier). */
    var syncCursor: Long
        get() = prefs.getLong("syncCursor", 0L)
        set(v) { prefs.edit().putLong("syncCursor", v).apply() }
    /** Zeitpunkt (Geraeteuhr) des letzten erfolgreichen Hochladens. */
    var lastPush: Long
        get() = prefs.getLong("lastPush", 0L)
        set(v) { prefs.edit().putLong("lastPush", v).apply() }
    var lastSyncAt: Long
        get() = prefs.getLong("lastSyncAt", 0L)
        set(v) { prefs.edit().putLong("lastSyncAt", v).apply() }
    var sigUploaded: Set<String>
        get() = prefs.getStringSet("sigUploaded", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("sigUploaded", HashSet(v)).apply() }
    var archiveUploaded: Set<String>
        get() = prefs.getStringSet("archiveUploaded", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("archiveUploaded", HashSet(v)).apply() }

    val syncConfigured: Boolean get() = syncUrl.isNotBlank() && syncToken.isNotBlank()

    fun resetSync() {
        prefs.edit().remove("syncUrl").remove("syncToken").remove("syncCursor").remove("lastPush")
            .remove("lastSyncAt").remove("sigUploaded").remove("archiveUploaded").apply()
    }

    @Synchronized
    fun entriesToPush(since: Long): List<Entry> =
        allEntries.filter { since == 0L || it.updatedAt > since }

    @Synchronized
    fun itemsToPush(since: Long): List<Pair<String, ManagedItem>> =
        _lists.value.flatMap { (key, items) -> items.filter { since == 0L || it.updatedAt > since }.map { key to it } }

    @Synchronized
    fun applyRemoteEntries(remote: List<Entry>) {
        if (remote.isEmpty()) return
        val map = LinkedHashMap<String, Entry>()
        for (e in allEntries) map[e.id] = e
        var changed = false
        for (r in remote) {
            val local = map[r.id]
            if (local == null || r.updatedAt > local.updatedAt) {
                map[r.id] = r
                changed = true
                if (r.deleted) File(sigDir, "${r.id}.png").delete()
            }
        }
        if (changed) commitEntries(map.values.toList())
    }

    @Synchronized
    fun applyRemoteItems(remote: List<Pair<String, ManagedItem>>) {
        if (remote.isEmpty()) return
        var all = _lists.value
        var changed = false
        for ((key, r) in remote) {
            val current = all[key].orEmpty()
            val local = current.firstOrNull { it.id == r.id }
            if (local == null) {
                all = all + (key to (current + r))
                changed = true
            } else if (r.updatedAt > local.updatedAt) {
                all = all + (key to current.map { if (it.id == r.id) r else it })
                changed = true
            }
        }
        if (changed) {
            saveLists(all)
            _lists.value = all
        }
    }

    fun signatureBytes(entryId: String): ByteArray? = signatureFile(entryId)?.readBytes()

    fun saveSignatureBytes(entryId: String, bytes: ByteArray) {
        File(sigDir, "$entryId.png").writeBytes(bytes)
    }

    // ---------- JSON ----------

    private fun loadEntries(): List<Entry> {
        if (!entriesFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(entriesFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val v = o.getJSONObject("v")
                val map = LinkedHashMap<String, String>()
                for (k in v.keys()) map[k] = v.getString(k)
                val t = o.getLong("t")
                Entry(
                    o.getString("id"), o.getString("form"), t, map, o.optString("name"),
                    updatedAt = o.optLong("u", t), deleted = o.optBoolean("d", false),
                )
            }
        } catch (e: Exception) {
            // Beschaedigte Datei nicht ueberschreiben, sondern sichern.
            entriesFile.renameTo(File(dir, "entries.corrupt.${System.currentTimeMillis()}.json"))
            emptyList()
        }
    }

    private fun saveEntries(list: List<Entry>) {
        val arr = JSONArray()
        for (e in list) {
            val v = JSONObject()
            for ((k, value) in e.values) v.put(k, value)
            arr.put(
                JSONObject()
                    .put("id", e.id).put("form", e.formId).put("t", e.timeMillis)
                    .put("name", e.signerName).put("v", v).put("u", e.updatedAt).put("d", e.deleted),
            )
        }
        writeAtomic(entriesFile, arr.toString())
    }

    private fun loadLists(): Map<String, List<ManagedItem>> {
        val result = LinkedHashMap<String, List<ManagedItem>>()
        var fileExisted = false
        if (listsFile.exists()) {
            try {
                val root = JSONObject(listsFile.readText())
                for (key in root.keys()) {
                    val arr = root.getJSONArray(key)
                    result[key] = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        val a = o.optJSONObject("attrs")
                        val attrs = LinkedHashMap<String, String>()
                        if (a != null) for (k in a.keys()) attrs[k] = a.getString(k)
                        ManagedItem(o.getString("id"), o.getString("name"), attrs, o.optBoolean("active", true), o.optLong("u", 0L))
                    }
                }
                fileExisted = true
            } catch (e: Exception) {
                listsFile.renameTo(File(dir, "lists.corrupt.${System.currentTimeMillis()}.json"))
                result.clear()
            }
        }
        var changed = !fileExisted
        if (!result.containsKey(ListKeys.DEVICES)) { result[ListKeys.DEVICES] = Seeds.devices; changed = true }
        if (!result.containsKey(ListKeys.DRINKS)) { result[ListKeys.DRINKS] = Seeds.drinks; changed = true }
        if (!result.containsKey(ListKeys.CLEANING)) { result[ListKeys.CLEANING] = Seeds.cleaning; changed = true }
        if (!result.containsKey(ListKeys.LIGHTS)) { result[ListKeys.LIGHTS] = Seeds.lights; changed = true }

        // Migration: neue Standardaufgaben im Reinigungsplan nachtragen (an der Stelle der Vorlage).
        val cur = result[ListKeys.CLEANING]
        if (cur != null) {
            val merged = ArrayList(cur)
            for ((i, seed) in Seeds.cleaning.withIndex()) {
                if (merged.none { it.id == seed.id }) {
                    val prevId = if (i > 0) Seeds.cleaning[i - 1].id else null
                    val at = merged.indexOfFirst { it.id == prevId }
                    val fresh = seed.copy(updatedAt = System.currentTimeMillis())
                    if (at >= 0) merged.add(at + 1, fresh) else merged.add(fresh)
                }
            }
            if (merged.size != cur.size) {
                result[ListKeys.CLEANING] = merged
                changed = true
            }
        }
        // Migration: Standardtemperatur fuer bereits gespeicherte Standardgeraete nachtragen.
        val devs = result[ListKeys.DEVICES]
        if (devs != null) {
            val seedDefaults = Seeds.devices.associate { it.id to it.attr("default") }
            val migrated = devs.map { d ->
                val sd = seedDefaults[d.id]
                if (sd != null && !d.attrs.containsKey("default")) d.copy(attrs = d.attrs + ("default" to sd), updatedAt = System.currentTimeMillis()) else d
            }
            if (migrated != devs) {
                result[ListKeys.DEVICES] = migrated
                changed = true
            }
        }
        if (changed) saveLists(result)
        return result
    }

    private fun saveLists(all: Map<String, List<ManagedItem>>) {
        val root = JSONObject()
        for ((key, items) in all) {
            val arr = JSONArray()
            for (it in items) {
                val a = JSONObject()
                for ((k, v) in it.attrs) a.put(k, v)
                arr.put(JSONObject().put("id", it.id).put("name", it.name).put("active", it.active).put("attrs", a).put("u", it.updatedAt))
            }
            root.put(key, arr)
        }
        writeAtomic(listsFile, root.toString())
    }

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }
}
